package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.KwikibotDsl
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.ApiFailure
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.long
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.throwOnError
import com.fenakhay.kwikibot.wikibase.entity.Entity
import com.fenakhay.kwikibot.wikibase.entity.LanguageValue
import com.fenakhay.kwikibot.wikibase.entity.SiteLink
import com.fenakhay.kwikibot.wikibase.value.DataValue
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Statement
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** One hit from an entity search: enough to choose between candidates, not the whole entity. */
public data class EntityMatch(
    /** The entity found. */
    val id: EntityId,
    /** Its label in the language searched, absent where it has none. */
    val label: String?,
    /** Its description, which is what usually separates two candidates. */
    val description: String?,
)

/** A statement as a write saved it, with the revision the write made. */
public data class SavedStatement(
    /** The statement as the repository has it now, its id included. */
    val statement: Statement,
    /** The entity's revision after the write, for the next write's base revision. */
    val revision: Long,
)

/** A lexeme's form as a write saved it, with the revision the write made. */
public data class SavedForm(
    /** The form as the repository has it now, its id included. */
    val form: Entity.Form,
    /** The lexeme's revision after the write, for the next write's base revision. */
    val revision: Long,
)

/** A lexeme's sense as a write saved it, with the revision the write made. */
public data class SavedSense(
    /** The sense as the repository has it now, its id included. */
    val sense: Entity.Sense,
    /** The lexeme's revision after the write, for the next write's base revision. */
    val revision: Long,
)

/**
 * Reading and writing Wikibase entities.
 *
 * A repository is a wiki of its own — Wikidata is not en.wiktionary — so this service is reached from the
 * repository handle rather than from the wiki a bot happens to be editing. Opening it is the caller's job
 * precisely so that the two wikis, their throttles and their sessions stay distinct.
 */
public interface EntityService {

    /** Fetches one entity, or `null` if there is no such entity. */
    public suspend fun entity(id: EntityId): Entity?

    /**
     * Fetches many entities in as few requests as the wiki allows.
     *
     * Ids that do not exist are absent from the result rather than present and empty.
     */
    public suspend fun entities(ids: Collection<EntityId>): Map<EntityId, Entity>

    /**
     * Fetches the entities about pages on one wiki, keyed by the title asked for.
     *
     * The wiki normalizes titles, so a request for `douglas adams` comes back under the title it was asked
     * for, matched to the entity through its sitelink.
     */
    public suspend fun forPages(site: String, titles: Collection<String>): Map<String, Entity>

    /**
     * Searches entities by label and alias.
     *
     * @throws IllegalArgumentException for [EntityId.Kind.MEDIA_INFO], which `wbsearchentities` does not
     *   offer as a type, and for [EntityId.Kind.UNKNOWN].
     */
    public suspend fun search(
        query: String,
        language: String = "en",
        kind: EntityId.Kind = EntityId.Kind.ITEM,
        limit: Int = SEARCH_LIMIT,
    ): List<EntityMatch>

    /**
     * Applies an edit to an existing entity and returns it as saved.
     *
     * Only what the block sets is touched; everything else on the entity is left alone unless
     * [EntityEdit.clear] says otherwise. Lemmas, a language or a lexical category set on an entity that is
     * not a lexeme are refused with an [IllegalArgumentException] before anything is sent.
     */
    public suspend fun edit(id: EntityId, block: EntityEdit.() -> Unit): Entity

    /**
     * Creates a new entity of [kind] and returns it.
     *
     * A lexeme cannot exist without its lemmas, its language and its lexical category, so creating one
     * without all three is refused with an [IllegalArgumentException] before anything is sent.
     */
    public suspend fun create(kind: EntityId.Kind, block: EntityEdit.() -> Unit): Entity

    /**
     * Adds a statement, or replaces the one whose [Statement.id] it carries.
     *
     * `wbsetclaim` finds the entity to change from the statement's id alone, and refuses a statement without
     * one, so a new statement is given an id made of [target] and a random UUID, as Wikibase makes them. A
     * lexeme's form or sense is a target like any other: `L1-F2` gives `L1-F2$` and a UUID.
     *
     * @param target the entity to change, which may be a form or a sense.
     * @param statement the statement to add or replace.
     * @param summary the edit summary.
     * @param baseRevision the revision the statement was computed from, so the repository can detect a
     *   conflicting edit. Leaving it unset means "save regardless".
     * @throws IllegalArgumentException when the statement's id belongs to an entity other than [target],
     *   since saving it would change that entity instead.
     */
    public suspend fun setStatement(
        target: EntityId,
        statement: Statement,
        summary: String = "",
        baseRevision: Long? = null,
    ): Statement

    /**
     * Adds or replaces [statement] on [target], as [setStatement] does, and gives back the entity's revision
     * after the write too, so that consecutive writes can each name the one before as their base revision.
     *
     * @throws IllegalArgumentException when the statement's id belongs to an entity other than [target].
     * @throws UnsupportedOperationException from an implementation that does not save statements this way.
     */
    public suspend fun saveStatement(
        target: EntityId,
        statement: Statement,
        summary: String = "",
        baseRevision: Long? = null,
    ): SavedStatement = throw UnsupportedOperationException("this EntityService does not save statements")

    /** Removes statements by their GUIDs. */
    public suspend fun removeStatements(
        statementIds: Collection<String>,
        summary: String = "",
        baseRevision: Long? = null,
    )

    /**
     * Merges one item into another, leaving the first as a redirect.
     *
     * @param from the item that becomes a redirect.
     * @param into the item that keeps everything.
     * @param ignoreConflicts which conflicting parts to overwrite rather than refuse on: `description`,
     *   `sitelink`, `statement`. Empty means refuse on any conflict, which is the right default, since a
     *   merge that silently drops a description cannot be reviewed.
     * @param summary the edit summary.
     */
    public suspend fun mergeItems(
        from: EntityId,
        into: EntityId,
        ignoreConflicts: Set<String> = emptySet(),
        summary: String = "",
    )

    /** Merges one lexeme into another. Lexemes merge by their own rules and their own module. */
    public suspend fun mergeLexemes(from: EntityId, into: EntityId, summary: String = "")

    /**
     * Points a spare entity at another as a redirect.
     *
     * Only an empty entity can be redirected; Wikibase refuses otherwise, which is what stops a redirect from
     * concealing existing content.
     */
    public suspend fun redirect(from: EntityId, to: EntityId)

    /**
     * Parses values the way Wikibase would, without saving anything.
     *
     * The only way to know whether a date string or a coordinate is one Wikibase accepts is to ask it. A bot
     * building statements from scraped text should ask before it saves rather than after it is reverted.
     *
     * @param dataType the Wikibase type name: `time`, `globe-coordinate`, `quantity`.
     * @param values the strings to parse.
     */
    public suspend fun parseValues(dataType: String, values: List<String>): List<DataValue>

    /**
     * Adds a form to a lexeme, through `wbladdform`, and returns it with the id the repository gave it.
     *
     * The lexeme modules take no edit summary: the repository writes its own from what changed. A wiki
     * without WikibaseLexeme raises [WikiError.Configuration.MissingExtension].
     *
     * @param lexeme the lexeme to add the form to.
     * @param representations how the form is spelled, by language code. A blank one is refused before
     *   anything is sent, since the repository trims it to nothing and refuses it.
     * @param grammaticalFeatures the items that make it this form: plural, genitive, past participle.
     * @param statements statements about the form, which cannot carry ids, as the form has none yet.
     * @param baseRevision the revision of the lexeme the form was computed from, so the repository can detect
     *   a conflicting edit. Leaving it unset means "save regardless".
     * @throws IllegalArgumentException when [lexeme] is not a lexeme, when there is nothing to add, or for a
     *   blank representation, a feature that is not an item, or a statement with an id.
     * @throws WikiError.Api with the code `not-found` for a lexeme that does not exist, `editconflict` when
     *   [baseRevision] is not the latest and the change cannot be merged, or `bad-request`,
     *   `unprocessable-request`, `inconsistent-language` or `not-recognized-language` for data it refuses.
     * @throws UnsupportedOperationException from an implementation that cannot edit lexemes.
     */
    public suspend fun addForm(
        lexeme: EntityId,
        representations: Map<String, String>,
        grammaticalFeatures: List<EntityId> = emptyList(),
        statements: Map<EntityId, List<Statement>> = emptyMap(),
        baseRevision: Long? = null,
    ): SavedForm = throw UnsupportedOperationException("this EntityService cannot edit lexemes")

    /**
     * Changes a form's representations and grammatical features, through `wbleditformelements`.
     *
     * Representations merge: the languages given are set, those in [removeRepresentations] removed, and the
     * rest left alone. Grammatical features do not: a list replaces the form's own, and `null` leaves them.
     * Statements on a form are changed with [setStatement] and [removeStatements], given the form's id.
     *
     * @param form the form to change, `L1-F2`.
     * @param representations spellings to set, by language code.
     * @param grammaticalFeatures the form's features in full, or `null` to leave them alone.
     * @param removeRepresentations the languages whose spelling to remove.
     * @param baseRevision the revision of the lexeme the change was computed from.
     * @throws IllegalArgumentException when [form] is not a form, when nothing would change, when a language
     *   is both set and removed, or for a blank representation or a feature that is not an item.
     * @throws WikiError.Api with the code `not-found` for a form that does not exist, `editconflict` for a
     *   conflict, or one of the codes [addForm] names for data the repository refuses.
     * @throws UnsupportedOperationException from an implementation that cannot edit lexemes.
     */
    public suspend fun editForm(
        form: EntityId,
        representations: Map<String, String> = emptyMap(),
        grammaticalFeatures: List<EntityId>? = null,
        removeRepresentations: Set<String> = emptySet(),
        baseRevision: Long? = null,
    ): SavedForm = throw UnsupportedOperationException("this EntityService cannot edit lexemes")

    /**
     * Removes a form from its lexeme, through `wblremoveform`, and returns the lexeme's new revision.
     *
     * @param form the form to remove, `L1-F2`.
     * @param baseRevision the revision of the lexeme the removal was decided on.
     * @throws IllegalArgumentException when [form] is not a form.
     * @throws WikiError.Api with the code `not-found` for a form that does not exist, or `editconflict`.
     * @throws UnsupportedOperationException from an implementation that cannot edit lexemes.
     */
    public suspend fun removeForm(form: EntityId, baseRevision: Long? = null): Long =
        throw UnsupportedOperationException("this EntityService cannot edit lexemes")

    /**
     * Adds a sense to a lexeme, through `wbladdsense`, and returns it with the id the repository gave it.
     *
     * @param lexeme the lexeme to add the sense to.
     * @param glosses what the sense means, by language code. A blank one is refused before anything is sent.
     * @param statements statements about the sense, which cannot carry ids, as the sense has none yet.
     * @param baseRevision the revision of the lexeme the sense was computed from.
     * @throws IllegalArgumentException when [lexeme] is not a lexeme, when there is nothing to add, or for a
     *   blank gloss or a statement with an id.
     * @throws WikiError.Api with the code `not-found` for a lexeme that does not exist, `editconflict` for a
     *   conflict, or one of the codes [addForm] names for data the repository refuses.
     * @throws UnsupportedOperationException from an implementation that cannot edit lexemes.
     */
    public suspend fun addSense(
        lexeme: EntityId,
        glosses: Map<String, String>,
        statements: Map<EntityId, List<Statement>> = emptyMap(),
        baseRevision: Long? = null,
    ): SavedSense = throw UnsupportedOperationException("this EntityService cannot edit lexemes")

    /**
     * Changes a sense's glosses, through `wbleditsenseelements`.
     *
     * Glosses merge as a form's representations do: the languages given are set, those in [removeGlosses]
     * removed, and the rest left alone.
     *
     * @param sense the sense to change, `L1-S1`.
     * @param glosses glosses to set, by language code.
     * @param removeGlosses the languages whose gloss to remove.
     * @param baseRevision the revision of the lexeme the change was computed from.
     * @throws IllegalArgumentException when [sense] is not a sense, when nothing would change, when a
     *   language is both set and removed, or for a blank gloss.
     * @throws WikiError.Api with the code `not-found` for a sense that does not exist, `editconflict` for a
     *   conflict, or one of the codes [addForm] names for data the repository refuses.
     * @throws UnsupportedOperationException from an implementation that cannot edit lexemes.
     */
    public suspend fun editSense(
        sense: EntityId,
        glosses: Map<String, String> = emptyMap(),
        removeGlosses: Set<String> = emptySet(),
        baseRevision: Long? = null,
    ): SavedSense = throw UnsupportedOperationException("this EntityService cannot edit lexemes")

    /**
     * Removes a sense from its lexeme, through `wblremovesense`, and returns the lexeme's new revision.
     *
     * @param sense the sense to remove, `L1-S1`.
     * @param baseRevision the revision of the lexeme the removal was decided on.
     * @throws IllegalArgumentException when [sense] is not a sense.
     * @throws WikiError.Api with the code `not-found` for a sense that does not exist, or `editconflict`.
     * @throws UnsupportedOperationException from an implementation that cannot edit lexemes.
     */
    public suspend fun removeSense(sense: EntityId, baseRevision: Long? = null): Long =
        throw UnsupportedOperationException("this EntityService cannot edit lexemes")

    /**
     * Checks every statement on [ids] against its properties' constraints, through `wbcheckconstraints`, and
     * returns what was found, by entity.
     *
     * The repository checks only what it has saved: there is no way to check a statement before saving it. A
     * bot checks after it saves, with the revision it made, or checks existing data. The answer is never
     * taken from a response cache, since a check made before a save says nothing of the data after it.
     *
     * Each entity asked for is a key, with its results statement by statement, main snak, then qualifiers,
     * then references: an empty list when nothing was found, and also for an entity that does not exist,
     * which the repository answers alike. A lexeme's forms and senses are entities of their own, checked when
     * asked for by their own ids. Ids go in batches of [BATCH_SIZE].
     *
     * @param ids the entities to check.
     * @param statuses what to report, which by default is what is wrong: anything else, such as
     *   [ConstraintStatus.COMPLIANCE], makes the answer far larger.
     * @throws IllegalArgumentException when [statuses] is empty or holds [ConstraintStatus.UNKNOWN], which
     *   cannot be asked for.
     * @throws WikiError.Configuration.MissingExtension on a wiki without WikibaseQualityConstraints.
     * @throws WikiError.Api with the code `invalid-entity-id` for an id the repository cannot read.
     * @throws UnsupportedOperationException from an implementation that cannot check constraints.
     */
    public suspend fun checkConstraints(
        ids: Collection<EntityId>,
        statuses: Set<ConstraintStatus> = ConstraintStatus.DEFAULT,
    ): Map<EntityId, List<ConstraintResult>> =
        throw UnsupportedOperationException("this EntityService cannot check constraints")

    /**
     * Checks single statements against their properties' constraints, by their GUIDs, through
     * `wbcheckconstraints`, and returns what was found, by statement.
     *
     * As with [checkConstraints], only saved statements can be checked, and the answer is never cached. Each
     * statement found is a key, with an empty list when nothing was found; a statement that does not exist is
     * left out. Statements go in batches of [BATCH_SIZE].
     *
     * @param statementIds the statements to check, `Q42$…`, spelled exactly as the repository spells them.
     * @param statuses what to report, as for [checkConstraints].
     * @throws IllegalArgumentException when [statuses] is empty or holds [ConstraintStatus.UNKNOWN].
     * @throws WikiError.Configuration.MissingExtension on a wiki without WikibaseQualityConstraints.
     * @throws WikiError.Api with the code `invalid-guid` for an id that is not a statement's.
     * @throws UnsupportedOperationException from an implementation that cannot check constraints.
     */
    public suspend fun checkStatementConstraints(
        statementIds: Collection<String>,
        statuses: Set<ConstraintStatus> = ConstraintStatus.DEFAULT,
    ): Map<String, List<ConstraintResult>> =
        throw UnsupportedOperationException("this EntityService cannot check constraints")

    /** The batch size the repository enforces. */
    public companion object {
        /** What `wbgetentities` accepts in one request. */
        public const val BATCH_SIZE: Int = 50

        /** A search page, matching the API default. */
        public const val SEARCH_LIMIT: Int = 7
    }
}

/**
 * The parts of an entity an edit sets and removes.
 *
 * Everything is optional and anything left unset is left alone, because `wbeditentity` merges by default:
 * sending only a label does not blank the statements. [clear] switches that off, and is kept explicit and
 * loud for that reason. The `remove` sets take out one language, one sitelink or one statement in the same
 * edit, without the whole entity going as it does under [clear].
 */
@KwikibotDsl
public class EntityEdit {

    /** Labels to set, by language code. */
    public var labels: Map<String, String> = emptyMap()

    /** The languages whose label to remove. */
    public var removeLabels: Set<String> = emptySet()

    /** Descriptions to set, by language code. */
    public var descriptions: Map<String, String> = emptyMap()

    /** The languages whose description to remove. */
    public var removeDescriptions: Set<String> = emptySet()

    /**
     * Aliases to set, by language code. Replaces the language entirely, and an empty list removes every alias
     * the language has.
     */
    public var aliases: Map<String, List<String>> = emptyMap()

    /**
     * Aliases to add, by language code, beside those the entity has. Unlike [aliases], the entity's other
     * aliases in the language need not be read first, so an editor's alias saved meanwhile is not lost.
     */
    public var addAliases: Map<String, List<String>> = emptyMap()

    /** Aliases to remove, by language code, leaving the language's others. */
    public var removeAliases: Map<String, List<String>> = emptyMap()

    /** Sitelinks to set, by wiki database name. */
    public var siteLinks: Map<String, SiteLink> = emptyMap()

    /** The wikis, by database name, whose sitelink to remove. */
    public var removeSiteLinks: Set<String> = emptySet()

    /** Statements to add or replace, grouped by property. */
    public var statements: Map<EntityId, List<Statement>> = emptyMap()

    /** The statements to remove, by their ids, `Q42$F078E5B3-…`. */
    public var removeStatements: Set<String> = emptySet()

    /**
     * Lemmas to set, by language code. Only a lexeme has them.
     *
     * A blank lemma is refused, since Wikibase trims it to nothing and reads that as removing the lemma.
     */
    public var lemmas: Map<String, String> = emptyMap()

    /**
     * The languages whose lemma to remove. Only a lexeme has lemmas, and Wikibase keeps it from losing all.
     */
    public var removeLemmas: Set<String> = emptySet()

    /** The item for the language a lexeme's word belongs to, `Q1860` for English. Only a lexeme has one. */
    public var lexemeLanguage: EntityId? = null

    /** The item for a lexeme's part of speech, `Q1084` for a noun. Only a lexeme has one. */
    public var lexicalCategory: EntityId? = null

    /** The edit summary. Wikibase prepends its own auto-summary to it. */
    public var summary: String = ""

    /** Whether to flag the edit as a bot edit. */
    public var bot: Boolean = true

    /** The revision the edit was computed from, so the repository can detect a conflict. */
    public var baseRevision: Long? = null

    /**
     * Replace the entity with what this edit sets, deleting everything else on it.
     *
     * Almost never what a bot wants: it discards work by editors the bot has never seen.
     */
    public var clear: Boolean = false

    /**
     * The `data` parameter, which is where `wbeditentity` takes the whole edit.
     *
     * A removal is the part's own entry with a `remove` key, as Wikibase reads one. Statements to remove are
     * named by id alone, which carries no property, so with any to remove the statements go as one flat list,
     * a shape `wbeditentity` takes as well as the one grouped by property.
     */
    internal fun data(): JsonObject = buildJsonObject {
        putTerms("labels", labels, removeLabels)
        putTerms("descriptions", descriptions, removeDescriptions)
        putAliases()
        if (siteLinks.isNotEmpty() || removeSiteLinks.isNotEmpty()) {
            put(
                "sitelinks",
                buildJsonObject {
                    EntityEncoder.encodeSiteLinks(siteLinks).forEach { [site, link] -> put(site, link) }
                    removeSiteLinks.forEach { site ->
                        putJsonObject(site) {
                            put("site", site)
                            put("remove", "")
                        }
                    }
                },
            )
        }
        when {
            removeStatements.isNotEmpty() ->
                put(
                    "claims",
                    buildJsonArray {
                        statements.values.flatten().forEach { add(EntityEncoder.encodeStatement(it)) }
                        removeStatements.forEach { id ->
                            add(
                                buildJsonObject {
                                    put("id", id)
                                    put("remove", "")
                                }
                            )
                        }
                    },
                )

            statements.isNotEmpty() -> put("claims", EntityEncoder.encodeStatements(statements))
        }
        putTerms("lemmas", lemmas, removeLemmas)
        lexemeLanguage?.let { put("language", it.value) }
        lexicalCategory?.let { put("lexicalCategory", it.value) }
    }

    /** Puts [values] to set and [removed] to remove under [key], or nothing when both are empty. */
    private fun JsonObjectBuilder.putTerms(key: String, values: Map<String, String>, removed: Set<String>) {
        if (values.isNotEmpty() || removed.isNotEmpty()) put(key, termChanges(values, removed))
    }

    /**
     * Puts the aliases to set, add and remove. A language [aliases] sets is not one [addAliases] or
     * [removeAliases] names, as [requireFits] makes sure: Wikibase reads a language's list as a replacement
     * only when nothing in it is marked to add or remove.
     */
    private fun JsonObjectBuilder.putAliases() {
        if (aliases.isEmpty() && addAliases.isEmpty() && removeAliases.isEmpty()) return
        val set = aliases.mapValues { [language, list] -> list.map { LanguageValue(language, it) } }
        put(
            "aliases",
            buildJsonObject {
                EntityEncoder.encodeAliases(set).forEach { [language, list] -> put(language, list) }
                (addAliases.keys + removeAliases.keys).forEach { language ->
                    putJsonArray(language) {
                        addAliases[language].orEmpty().forEach { add(aliasChange(language, it, "add")) }
                        removeAliases[language].orEmpty().forEach { add(aliasChange(language, it, "remove")) }
                    }
                }
            },
        )
    }

    /**
     * Refuses what an entity of [kind] cannot take, before anything is sent.
     *
     * Only a lexeme has lemmas, a language and a lexical category, and a new one needs all three. Each of the
     * two is an item, which `wbeditentity` checks only after it has read the lexeme. A part cannot be both
     * set and removed, a new entity has nothing to remove, and [clear] leaves nothing to remove either.
     */
    internal fun requireFits(kind: EntityId.Kind, creating: Boolean) {
        val lexemeParts =
            lemmas.isNotEmpty() ||
                removeLemmas.isNotEmpty() ||
                lexemeLanguage != null ||
                lexicalCategory != null
        require(kind == EntityId.Kind.LEXEME || !lexemeParts) {
            "only a lexeme has lemmas, a language and a lexical category, and $kind is not one"
        }
        if (kind == EntityId.Kind.LEXEME && creating) {
            require(lemmas.isNotEmpty()) { "a new lexeme needs lemmas" }
            require(lexemeLanguage != null) { "a new lexeme needs a language" }
            require(lexicalCategory != null) { "a new lexeme needs a lexical category" }
        }
        requireTerms(lemmas, "lemma")
        lexemeLanguage?.let { requireItem(it, "a lexeme's language") }
        lexicalCategory?.let { requireItem(it, "a lexical category") }
        requireRemovals(creating)
    }

    private fun requireRemovals(creating: Boolean) {
        val removes =
            listOf(removeLabels, removeDescriptions, removeSiteLinks, removeStatements, removeLemmas).any {
                it.isNotEmpty()
            } || removeAliases.isNotEmpty()
        require(!(removes && creating)) { "a new entity has nothing to remove" }
        require(!(removes && clear)) { "clear removes everything already, so nothing else can be removed" }
        requireApart(labels.keys, removeLabels, "label")
        requireApart(descriptions.keys, removeDescriptions, "description")
        requireApart(lemmas.keys, removeLemmas, "lemma")
        requireApart(siteLinks.keys, removeSiteLinks, "sitelink")
        requireApart(statements.values.flatten().mapNotNull { it.id }.toSet(), removeStatements, "statement")
        val replaced = aliases.keys intersect (addAliases.keys + removeAliases.keys)
        require(replaced.isEmpty()) {
            "aliases replace a language whole, so ${replaced.joinToString()} cannot also have aliases " +
                "added or removed"
        }
        addAliases.forEach { [language, added] ->
            val both = added.toSet() intersect removeAliases[language].orEmpty().toSet()
            require(both.isEmpty()) {
                "an alias cannot be both added and removed in '$language': ${both.joinToString()}"
            }
        }
    }
}

/**
 * The Wikibase repository reached through this wiki.
 *
 * Constructed per call rather than cached on [Wiki], since the service holds nothing but the transport it was
 * given.
 */
public fun Wiki.wikibase(): EntityService = ApiEntityService(transport, tokens)

internal class ApiEntityService(
    private val transport: MediaWikiTransport,
    private val tokens: TokenStore,
) : EntityService {

    override suspend fun entity(id: EntityId): Entity? = entities(listOf(id))[id]

    override suspend fun entities(ids: Collection<EntityId>): Map<EntityId, Entity> {
        if (ids.isEmpty()) return emptyMap()

        val found = mutableMapOf<EntityId, Entity>()
        for (batch in ids.distinct().chunked(EntityService.BATCH_SIZE)) {
            val response =
                transport
                    .call(
                        ApiRequest.of(
                            "wbgetentities",
                            "ids" to batch.joinToString("|") { it.value },
                        )
                    )
                    .throwOnError()
            found += EntityDecoder.decodeAll(response)
        }
        return found
    }

    /**
     * The items linked to [titles] on [site], keyed by the title asked for.
     *
     * The response says nothing about which requested title produced which entity, so the mapping is rebuilt
     * from the sitelinks: the same relation, read back. A title differing only in the case of its first
     * letter is the same page, since MediaWiki capitalizes it, and the caller should not have to.
     */
    override suspend fun forPages(site: String, titles: Collection<String>): Map<String, Entity> {
        if (titles.isEmpty()) return emptyMap()

        val byTitle = mutableMapOf<String, Entity>()
        for (batch in titles.distinct().chunked(EntityService.BATCH_SIZE)) {
            val response =
                transport
                    .call(
                        ApiRequest.of(
                            "wbgetentities",
                            "sites" to site,
                            "titles" to batch.joinToString("|"),
                        )
                    )
                    .throwOnError()

            val linked =
                EntityDecoder.decodeAll(response)
                    .values
                    .filterIsInstance<Entity.Item>()
                    .mapNotNull { item -> item.siteLink(site)?.let { it.title to item } }
                    .toMap()

            for (title in batch) {
                val entity =
                    linked[title]
                        ?: linked.entries.firstOrNull { it.key.equals(title, ignoreCase = true) }?.value
                if (entity != null) byTitle[title] = entity
            }
        }
        return byTitle
    }

    /**
     * Searches for entities of [kind] by label or alias in [language]. `wbsearchentities` does not list
     * mediainfo among the types it takes: Commons answers `type=mediainfo` with a `badvalue` error rather
     * than an empty list, so a search for one is refused here.
     */
    override suspend fun search(
        query: String,
        language: String,
        kind: EntityId.Kind,
        limit: Int,
    ): List<EntityMatch> {
        require(kind != EntityId.Kind.MEDIA_INFO && kind != EntityId.Kind.UNKNOWN) {
            "wbsearchentities cannot search for $kind entities; search the File namespace with list=search"
        }

        val response =
            transport
                .call(
                    ApiRequest.of(
                        "wbsearchentities",
                        "search" to query,
                        "language" to language,
                        "uselang" to language,
                        "type" to kind.entityType,
                        "limit" to limit.toString(),
                    )
                )
                .throwOnError()

        return response.array("search").objects().map { hit ->
            EntityMatch(
                id = EntityId(hit.string("id")!!),
                label = hit.string("label"),
                description = hit.string("description"),
            )
        }
    }

    override suspend fun edit(id: EntityId, block: EntityEdit.() -> Unit): Entity {
        val builder = EntityEdit().apply(block)
        builder.requireFits(id.kind, creating = false)
        return editEntity(builder) { put("id", id.value) }
    }

    override suspend fun create(kind: EntityId.Kind, block: EntityEdit.() -> Unit): Entity {
        val builder = EntityEdit().apply(block)
        val type = kind.entityType
        require(type != "unknown") { "cannot create an entity of kind $kind" }
        builder.requireFits(kind, creating = true)
        return editEntity(builder) { put("new", type) }
    }

    override suspend fun setStatement(
        target: EntityId,
        statement: Statement,
        summary: String,
        baseRevision: Long?,
    ): Statement =
        EntityDecoder.decodeStatement(
            claimOf(writeStatement(target, statement, summary, baseRevision), target)
        )

    override suspend fun saveStatement(
        target: EntityId,
        statement: Statement,
        summary: String,
        baseRevision: Long?,
    ): SavedStatement {
        val response = writeStatement(target, statement, summary, baseRevision)
        val revision =
            response.obj("pageinfo")?.long("lastrevid")
                ?: throw WikiError.Api(
                    "norevision",
                    "wbsetclaim named no revision for ${target.value}",
                    "wbsetclaim",
                )
        return SavedStatement(EntityDecoder.decodeStatement(claimOf(response, target)), revision)
    }

    /** The claim a `wbsetclaim` answer holds. */
    private fun claimOf(response: JsonObject, target: EntityId): JsonObject =
        response.obj("claim")
            ?: throw WikiError.Api(
                "noclaim",
                "wbsetclaim returned no claim for ${target.value}",
                "wbsetclaim",
            )

    private suspend fun writeStatement(
        target: EntityId,
        statement: Statement,
        summary: String,
        baseRevision: Long?,
    ): JsonObject {
        val owner = statement.id?.substringBefore(GUID_SEPARATOR)
        require(owner == null || owner.equals(target.value, ignoreCase = true)) {
            "statement ${statement.id} belongs to $owner, not to ${target.value}"
        }
        val identified = statement.id?.let { statement } ?: statement.copy(id = newStatementId(target))
        return write("wbsetclaim") {
            put("claim", EntityEncoder.encodeStatement(identified).toString())
            put("summary", summary)
            put("bot", "1")
            baseRevision?.let { put("baserevid", it.toString()) }
        }
    }

    override suspend fun removeStatements(
        statementIds: Collection<String>,
        summary: String,
        baseRevision: Long?,
    ) {
        if (statementIds.isEmpty()) return

        write("wbremoveclaims") {
            put("claim", statementIds.joinToString("|"))
            put("summary", summary)
            put("bot", "1")
            baseRevision?.let { put("baserevid", it.toString()) }
        }
    }

    override suspend fun mergeItems(
        from: EntityId,
        into: EntityId,
        ignoreConflicts: Set<String>,
        summary: String,
    ) {
        write("wbmergeitems") {
            put("fromid", from.value)
            put("toid", into.value)
            if (ignoreConflicts.isNotEmpty()) {
                put("ignoreconflicts", ignoreConflicts.joinToString("|"))
            }
            put("summary", summary)
            put("bot", "1")
        }
    }

    override suspend fun mergeLexemes(from: EntityId, into: EntityId, summary: String) {
        write("wblmergelexemes") {
            put("source", from.value)
            put("target", into.value)
            put("summary", summary)
            put("bot", "1")
        }
    }

    override suspend fun redirect(from: EntityId, to: EntityId) {
        write("wbcreateredirect") {
            put("from", from.value)
            put("to", to.value)
            put("bot", "1")
        }
    }

    override suspend fun parseValues(dataType: String, values: List<String>): List<DataValue> {
        if (values.isEmpty()) return emptyList()

        val response =
            transport
                .call(
                    ApiRequest.of(
                        "wbparsevalue",
                        "datatype" to dataType,
                        "values" to values.joinToString("|"),
                    )
                )
                .throwOnError()

        return response.array("results").objects().map { EntityDecoder.decodeValue(it) }
    }

    override suspend fun addForm(
        lexeme: EntityId,
        representations: Map<String, String>,
        grammaticalFeatures: List<EntityId>,
        statements: Map<EntityId, List<Statement>>,
        baseRevision: Long?,
    ): SavedForm {
        requireKind(lexeme, EntityId.Kind.LEXEME)
        requireNewStatements(statements, "form")
        val data = buildJsonObject {
            if (representations.isNotEmpty()) {
                put("representations", terms(representations, emptySet(), "representation"))
            }
            if (grammaticalFeatures.isNotEmpty()) put("grammaticalFeatures", features(grammaticalFeatures))
            if (statements.isNotEmpty()) put("claims", EntityEncoder.encodeStatements(statements))
        }
        require(data.isNotEmpty()) {
            "a new form needs a representation, a grammatical feature or a statement"
        }
        val response = lexemeWrite("wbladdform", "lexemeId" to lexeme, data, baseRevision)
        return savedForm(response, "wbladdform")
    }

    override suspend fun editForm(
        form: EntityId,
        representations: Map<String, String>,
        grammaticalFeatures: List<EntityId>?,
        removeRepresentations: Set<String>,
        baseRevision: Long?,
    ): SavedForm {
        requireKind(form, EntityId.Kind.FORM)
        val data = buildJsonObject {
            if (representations.isNotEmpty() || removeRepresentations.isNotEmpty()) {
                put("representations", terms(representations, removeRepresentations, "representation"))
            }
            grammaticalFeatures?.let { put("grammaticalFeatures", features(it)) }
        }
        require(data.isNotEmpty()) { "an edit of ${form.value} has to change something" }
        val response = lexemeWrite("wbleditformelements", "formId" to form, data, baseRevision)
        return savedForm(response, "wbleditformelements")
    }

    override suspend fun removeForm(form: EntityId, baseRevision: Long?): Long {
        requireKind(form, EntityId.Kind.FORM)
        val response = lexemeWrite("wblremoveform", "id" to form, data = null, baseRevision)
        return revisionOf(response, "wblremoveform")
    }

    override suspend fun addSense(
        lexeme: EntityId,
        glosses: Map<String, String>,
        statements: Map<EntityId, List<Statement>>,
        baseRevision: Long?,
    ): SavedSense {
        requireKind(lexeme, EntityId.Kind.LEXEME)
        requireNewStatements(statements, "sense")
        val data = buildJsonObject {
            if (glosses.isNotEmpty()) put("glosses", terms(glosses, emptySet(), "gloss"))
            if (statements.isNotEmpty()) put("claims", EntityEncoder.encodeStatements(statements))
        }
        require(data.isNotEmpty()) { "a new sense needs a gloss or a statement" }
        val response = lexemeWrite("wbladdsense", "lexemeId" to lexeme, data, baseRevision)
        return savedSense(response, "wbladdsense")
    }

    override suspend fun editSense(
        sense: EntityId,
        glosses: Map<String, String>,
        removeGlosses: Set<String>,
        baseRevision: Long?,
    ): SavedSense {
        requireKind(sense, EntityId.Kind.SENSE)
        require(glosses.isNotEmpty() || removeGlosses.isNotEmpty()) {
            "an edit of ${sense.value} has to change something"
        }
        val data = buildJsonObject { put("glosses", terms(glosses, removeGlosses, "gloss")) }
        val response = lexemeWrite("wbleditsenseelements", "senseId" to sense, data, baseRevision)
        return savedSense(response, "wbleditsenseelements")
    }

    override suspend fun removeSense(sense: EntityId, baseRevision: Long?): Long {
        requireKind(sense, EntityId.Kind.SENSE)
        val response = lexemeWrite("wblremovesense", "id" to sense, data = null, baseRevision)
        return revisionOf(response, "wblremovesense")
    }

    override suspend fun checkConstraints(
        ids: Collection<EntityId>,
        statuses: Set<ConstraintStatus>,
    ): Map<EntityId, List<ConstraintResult>> {
        val status = statusesOf(statuses)
        val found = mutableMapOf<EntityId, List<ConstraintResult>>()
        for (batch in ids.distinct().chunked(EntityService.BATCH_SIZE)) {
            val checked = check("id" to batch.joinToString("|") { it.value }, status)
            val asked = batch.associateBy { it.value.uppercase() }
            checked.forEach { [entity, statements] ->
                asked[entity.uppercase()]?.let { found[it] = statements.values.flatten() }
            }
        }
        return found
    }

    override suspend fun checkStatementConstraints(
        statementIds: Collection<String>,
        statuses: Set<ConstraintStatus>,
    ): Map<String, List<ConstraintResult>> {
        val status = statusesOf(statuses)
        val found = mutableMapOf<String, List<ConstraintResult>>()
        for (batch in statementIds.distinct().chunked(EntityService.BATCH_SIZE)) {
            check("claimid" to batch.joinToString("|"), status).values.forEach { found += it }
        }
        return found
    }

    /**
     * Runs one `wbcheckconstraints` request for [target], `id` or `claimid` and its values.
     *
     * A wiki without WikibaseQualityConstraints answers that it does not know the action, as it does for a
     * lexeme module, which is raised as the missing extension it is.
     */
    private suspend fun check(
        target: Pair<String, String>,
        status: String,
    ): Map<String, Map<String, List<ConstraintResult>>> {
        val request = ApiRequest.of(ConstraintDecoder.MODULE, target, "status" to status)
        val response = transport.call(request.copy(cacheable = false))
        ApiFailure.from(response)?.let { failure ->
            throw if (failure.isUnknownAction()) {
                WikiError.Configuration.MissingExtension(CONSTRAINTS_EXTENSION)
            } else {
                failure.toWikiError()
            }
        }
        return ConstraintDecoder.decode(response)
    }

    private fun statusesOf(statuses: Set<ConstraintStatus>): String {
        require(statuses.isNotEmpty()) { "a constraint check needs at least one status to report" }
        require(ConstraintStatus.UNKNOWN !in statuses) {
            "UNKNOWN is what a status this library does not know reads as, and cannot be asked for"
        }
        return statuses.sortedBy { it.ordinal }.joinToString("|") { it.wireName }
    }

    /**
     * Runs one write to a WikibaseLexeme module.
     *
     * These modules take the entity under a name of their own, the change as JSON in `data`, and no summary.
     * A wiki without the extension answers that it does not know the action, which is raised as the missing
     * extension it is; a refusal on protection grounds is raised as a denied permission, as it would be for
     * any other write.
     */
    private suspend fun lexemeWrite(
        action: String,
        target: Pair<String, EntityId>,
        data: JsonObject?,
        baseRevision: Long?,
    ): JsonObject =
        write(action, ::lexemeError) {
            put(target.first, target.second.value)
            data?.let { put("data", it.toString()) }
            put("bot", "1")
            baseRevision?.let { put("baserevid", it.toString()) }
        }

    private fun lexemeError(failure: ApiFailure): WikiError =
        when {
            failure.isUnknownAction() -> WikiError.Configuration.MissingExtension(LEXEME_EXTENSION)

            failure.code in PROTECTED -> WikiError.Auth.PermissionDenied(failure.text)

            else -> failure.toWikiError()
        }

    /** Whether [this] is MediaWiki saying it has no such action, which is how a missing extension shows. */
    private fun ApiFailure.isUnknownAction(): Boolean =
        code == UNKNOWN_ACTION || (code == BAD_VALUE && module == MAIN_MODULE)

    private fun savedForm(response: JsonObject, action: String): SavedForm {
        val form = response.obj("form") ?: throw WikiError.Api("noform", "$action returned no form", action)
        return SavedForm(EntityDecoder.decodeForm(form), revisionOf(response, action))
    }

    private fun savedSense(response: JsonObject, action: String): SavedSense {
        val sense =
            response.obj("sense") ?: throw WikiError.Api("nosense", "$action returned no sense", action)
        return SavedSense(EntityDecoder.decodeSense(sense), revisionOf(response, action))
    }

    private fun revisionOf(response: JsonObject, action: String): Long =
        response.long("lastrevid")
            ?: throw WikiError.Api("norevision", "$action returned no revision", action)

    private suspend fun editEntity(
        edit: EntityEdit,
        target: MutableMap<String, String>.() -> Unit,
    ): Entity {
        val response =
            write("wbeditentity") {
                target()
                put("data", edit.data().toString())
                put("summary", edit.summary)
                if (edit.bot) put("bot", "1")
                if (edit.clear) put("clear", "1")
                edit.baseRevision?.let { put("baserevid", it.toString()) }
            }

        val entity =
            response.obj("entity")
                ?: throw WikiError.Api(
                    "noentity",
                    "wbeditentity returned no entity",
                    "wbeditentity",
                )
        return EntityDecoder.decode(entity)
    }

    /**
     * Runs one write, refreshing the token if the repository rejects it. The transport hands error blocks
     * back rather than throwing, so a stale token is raised here for [TokenStore.withFreshToken] to see it
     * and retry. A write that would clash with another entity is raised as the [EntityConflict] it is, and
     * any other refusal as [error] makes it.
     */
    private suspend fun write(
        action: String,
        error: (ApiFailure) -> WikiError = ApiFailure::toWikiError,
        params: MutableMap<String, String>.() -> Unit,
    ): JsonObject = tokens.withFreshToken { token ->
        val response =
            transport.call(
                ApiRequest(
                    buildMap {
                        put("action", action)
                        params()
                        put("assert", "user")
                        put("token", token)
                    },
                    RequestKind.WRITE,
                )
            )

        ApiFailure.from(response)?.let { failure ->
            if (failure.code == BAD_TOKEN) throw WikiError.Auth.BadToken(TokenStore.CSRF)
            throw EntityConflicts.from(response, failure) ?: error(failure)
        }
        response
    }

    private companion object {
        const val BAD_TOKEN = "badtoken"

        /** What MediaWiki answers for an action it does not have, with the parameter's module, `main`. */
        const val BAD_VALUE = "badvalue"
        const val MAIN_MODULE = "main"

        /** What MediaWiki before 1.35 answered for an action it does not have. */
        const val UNKNOWN_ACTION = "unknown_action"

        const val LEXEME_EXTENSION = "WikibaseLexeme"

        const val CONSTRAINTS_EXTENSION = "WikibaseQualityConstraints"

        /** The codes MediaWiki gives a write refused because the page is protected. */
        val PROTECTED = setOf("protectedpage", "cascadeprotected", "protectednamespace", "cantedit")
    }
}

/** The character between the entity and the UUID in a statement's id. */
private const val GUID_SEPARATOR = '$'

/** A new statement's id on [target], an entity id and a random UUID, as Wikibase makes them. */
private fun newStatementId(target: EntityId): String = "${target.value}$GUID_SEPARATOR${Uuid.random()}"

private fun requireKind(id: EntityId, kind: EntityId.Kind) {
    require(id.kind == kind) { "${id.value} is not a ${kind.entityType}" }
}

private fun requireItem(id: EntityId, what: String) {
    require(id.kind == EntityId.Kind.ITEM) { "$what has to be an item, and ${id.value} is not one" }
}

/**
 * Refuses blank text in [values].
 *
 * The lexeme modules trim every term to its NFC form first and then refuse it as empty, or, for a lemma, read
 * the emptiness as a removal, so a blank term is never what was meant.
 */
private fun requireTerms(values: Map<String, String>, what: String) {
    values.forEach { [language, text] ->
        require(text.isNotBlank()) { "a $what cannot be blank, and the one in '$language' is" }
    }
}

/** Refuses statements with ids for a form or sense that has none yet, and so no ids to give them. */
private fun requireNewStatements(statements: Map<EntityId, List<Statement>>, what: String) {
    val identified = statements.values.flatten().mapNotNull { it.id }
    require(identified.isEmpty()) {
        "the statements on a new $what cannot have ids, and ${identified.joinToString()} do"
    }
}

/**
 * Representations or glosses as the lexeme modules take them: `{language, value}` to set a language, and
 * `{language, remove}` to remove it, keyed by the language, which has to match.
 */
private fun terms(values: Map<String, String>, removed: Set<String>, what: String): JsonObject {
    requireTerms(values, what)
    requireApart(values.keys, removed, what)
    return termChanges(values, removed)
}

/**
 * Terms as Wikibase takes them, in an entity edit or a lexeme module alike: `{language, value}` to set a
 * language and `{language, remove}` to remove it, keyed by the language.
 */
private fun termChanges(values: Map<String, String>, removed: Set<String>): JsonObject = buildJsonObject {
    values.forEach { [language, text] ->
        putJsonObject(language) {
            put("language", language)
            put("value", text)
        }
    }
    removed.forEach { language ->
        putJsonObject(language) {
            put("language", language)
            put("remove", "")
        }
    }
}

/** Refuses a [what] that is in both [set] and [removed]. */
private fun requireApart(set: Set<String>, removed: Set<String>, what: String) {
    val both = set intersect removed
    require(both.isEmpty()) { "a $what cannot be both set and removed in ${both.joinToString()}" }
}

/**
 * One alias to add or to remove, as [change] says: `{language, value, add}` or `{language, value, remove}`.
 */
private fun aliasChange(language: String, alias: String, change: String): JsonObject = buildJsonObject {
    put("language", language)
    put("value", alias)
    put(change, "")
}

private fun features(items: List<EntityId>): JsonArray {
    items.forEach { requireItem(it, "a grammatical feature") }
    return buildJsonArray { items.forEach { add(it.value) } }
}

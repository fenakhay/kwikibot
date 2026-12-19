import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.bindings.wikibase.addFormWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.addSenseWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.constraintStatusesOf
import com.fenakhay.kwikibot.bindings.wikibase.editFormWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.editSenseWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.mergeItemsWithDefaults
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.wikibase.ConstraintResult as ClientConstraintResult
import com.fenakhay.kwikibot.wikibase.ConstraintStatus as ClientConstraintStatus
import com.fenakhay.kwikibot.wikibase.EntityEdit
import com.fenakhay.kwikibot.wikibase.EntityService as ClientEntityService
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.wikibase
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/** What `wbgetentities` accepts in one request. */
@JsExport public const val ENTITY_BATCH_SIZE: Int = ClientEntityService.BATCH_SIZE

/** How many hits `wiki.entities.search` asks for unless told otherwise. */
@JsExport public const val ENTITY_SEARCH_LIMIT: Int = ClientEntityService.SEARCH_LIMIT

/** Reading and writing a Wikibase repository's entities. Reached as `wiki.entities`. */
@JsExport
public class EntityService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    private val entities: ClientEntityService
        get() = wiki.wikibase()

    /** The entity [id], such as `"Q42"`, or `null` when there is none. */
    public fun entity(id: String): Promise<Entity?> = scope.promise {
        entities.entity(EntityId(id))?.let(::Entity)
    }

    /**
     * The entities [ids] names, by id, in as few requests as the wiki allows. An id that does not exist is
     * left out.
     */
    public fun entities(ids: Array<String>): Promise<Record<String, Entity>> = scope.promise {
        entities
            .entities(ids.map(::EntityId))
            .entries
            .associate { [id, entity] -> id.value to entity }
            .toRecord(::Entity)
    }

    /**
     * The entities about [titles] on the wiki with database name [site], each with the title asked for. A
     * title no entity is about is left out.
     */
    public fun forPages(site: String, titles: Array<String>): Promise<Array<EntityOfPage>> = scope.promise {
        entities
            .forPages(site, titles.toList())
            .map { [title, entity] -> EntityOfPage(title, Entity(entity)) }
            .toTypedArray()
    }

    /**
     * Searches entities by label and alias in [language]. [kind] is `"item"`, `"property"`, `"lexeme"`,
     * `"form"` or `"sense"`; the wiki does not search `"mediainfo"`, and asking for it or `"unknown"`
     * rejects.
     */
    public fun search(
        query: String,
        language: String = "en",
        kind: EntitySearchKind = "item".unsafeCast<EntitySearchKind>(),
        limit: Int = ENTITY_SEARCH_LIMIT,
    ): Promise<Array<EntityMatch>> = scope.promise {
        entities
            .search(query, language, entityKindOf(kind.unsafeCast<String>()), limit)
            .map(::EntityMatch)
            .toTypedArray()
    }

    /**
     * Applies [options] to the existing entity [id], and answers with it as saved.
     *
     * Lemmas, a language or a lexical category on an entity that is not a lexeme reject before anything is
     * sent.
     */
    public fun edit(id: String, options: EntityEditOptions): Promise<Entity> = scope.promise {
        Entity(entities.edit(EntityId(id)) { apply(options) })
    }

    /**
     * Creates an entity of [kind] with what [options] sets, and answers with it. [kind] is `"item"`,
     * `"property"`, `"lexeme"`, `"form"`, `"sense"` or `"mediainfo"`.
     *
     * A lexeme needs `lemmas`, `lexemeLanguage` and `lexicalCategory`, and without any of them rejects before
     * anything is sent.
     */
    public fun create(kind: NewEntityKind, options: EntityEditOptions): Promise<Entity> = scope.promise {
        Entity(entities.create(entityKindOf(kind.unsafeCast<String>())) { apply(options) })
    }

    /**
     * Adds [statement] to the entity [target], or replaces the one whose id it carries, and answers with it
     * as saved. [baseRevision] is the revision it was computed from, so the repository can detect a conflict.
     */
    public fun setStatement(
        target: String,
        statement: Claim,
        summary: String = "",
        baseRevision: Double? = null,
    ): Promise<Claim> = scope.promise {
        Claim(entities.setStatement(EntityId(target), statement.statement, summary, baseRevision?.toLong()))
    }

    /** Removes the statements with the ids [statementIds]. */
    public fun removeStatements(
        statementIds: Array<String>,
        summary: String = "",
        baseRevision: Double? = null,
    ): Promise<Unit> = scope.promiseVoid {
        entities.removeStatements(statementIds.toList(), summary, baseRevision?.toLong())
    }

    /**
     * Merges the item [from] into the item [into], leaving the first as a redirect. [ignoreConflicts] says
     * which conflicting parts to overwrite rather than refuse on: `"description"`, `"sitelink"`,
     * `"statement"`.
     */
    public fun mergeItems(
        from: String,
        into: String,
        ignoreConflicts: Array<MergeConflict>? = null,
        summary: String = "",
    ): Promise<Unit> = scope.promiseVoid {
        entities.mergeItemsWithDefaults(from, into, ignoreConflicts?.map { it.unsafeCast<String>() }, summary)
    }

    /** Merges the lexeme [from] into the lexeme [into]. */
    public fun mergeLexemes(from: String, into: String, summary: String = ""): Promise<Unit> =
        scope.promiseVoid {
            entities.mergeLexemes(EntityId(from), EntityId(into), summary)
        }

    /** Points the empty entity [from] at the entity [to] as a redirect. */
    public fun redirect(from: String, to: String): Promise<Unit> = scope.promiseVoid {
        entities.redirect(EntityId(from), EntityId(to))
    }

    /**
     * Parses [values] the way Wikibase would, without saving anything. [dataType] is the Wikibase type name:
     * `"time"`, `"globe-coordinate"`, `"quantity"`.
     */
    public fun parseValues(dataType: String, values: Array<String>): Promise<Array<DataValue>> =
        scope.promise {
            entities.parseValues(dataType, values.toList()).map(::DataValue).toTypedArray()
        }

    /**
     * Adds a form spelled [representations], by language code, to the lexeme [lexeme], and answers with it
     * and the lexeme's new revision. Rejects with `"missing-extension"` on a wiki without WikibaseLexeme, and
     * before sending anything when there is nothing to add or a representation is blank.
     */
    public fun addForm(
        lexeme: String,
        representations: Record<String, String>,
        options: AddFormOptions? = null,
    ): Promise<SavedForm> = scope.promise {
        val saved =
            entities.addFormWithDefaults(
                lexeme,
                representations.toMap(),
                options?.grammaticalFeatures?.asList(),
                options?.statements?.let(::statementsOf),
                options?.baseRevision?.toLong(),
            )
        SavedForm(saved)
    }

    /**
     * Changes the form [form], such as `"L1-F2"`, as [options] says, and answers with it. Representations
     * merge, while grammatical features given replace the form's own.
     */
    public fun editForm(form: String, options: EditFormOptions): Promise<SavedForm> = scope.promise {
        val saved =
            entities.editFormWithDefaults(
                form,
                options.representations?.toMap(),
                options.grammaticalFeatures?.asList(),
                options.removeRepresentations?.asList(),
                options.baseRevision?.toLong(),
            )
        SavedForm(saved)
    }

    /** Removes the form [form] from its lexeme, and answers with the lexeme's new revision. */
    public fun removeForm(form: String, baseRevision: Double? = null): Promise<Double> = scope.promise {
        entities.removeForm(EntityId(form), baseRevision?.toLong()).toDouble()
    }

    /**
     * Adds a sense meaning [glosses], by language code, to the lexeme [lexeme], and answers with it and the
     * lexeme's new revision.
     */
    public fun addSense(
        lexeme: String,
        glosses: Record<String, String>,
        options: AddSenseOptions? = null,
    ): Promise<SavedSense> = scope.promise {
        val saved =
            entities.addSenseWithDefaults(
                lexeme,
                glosses.toMap(),
                options?.statements?.let(::statementsOf),
                options?.baseRevision?.toLong(),
            )
        SavedSense(saved)
    }

    /**
     * Changes the glosses of the sense [sense], such as `"L1-S1"`, as [options] says, and answers with it.
     */
    public fun editSense(sense: String, options: EditSenseOptions): Promise<SavedSense> = scope.promise {
        val saved =
            entities.editSenseWithDefaults(
                sense,
                options.glosses?.toMap(),
                options.removeGlosses?.asList(),
                options.baseRevision?.toLong(),
            )
        SavedSense(saved)
    }

    /** Removes the sense [sense] from its lexeme, and answers with the lexeme's new revision. */
    public fun removeSense(sense: String, baseRevision: Double? = null): Promise<Double> = scope.promise {
        entities.removeSense(EntityId(sense), baseRevision?.toLong()).toDouble()
    }

    /**
     * Checks every statement on the entities [ids] against its properties' constraints, and answers with what
     * was found, by entity: an empty list when nothing was, and for an entity that does not exist.
     *
     * Only what the repository has saved can be checked, so a bot checks after it saves, or checks existing
     * data. Rejects with `"missing-extension"` on a wiki without WikibaseQualityConstraints.
     */
    public fun checkConstraints(
        ids: Array<String>,
        options: CheckConstraintsOptions? = null,
    ): Promise<Record<String, Array<ConstraintResult>>> = scope.promise {
        entities
            .checkConstraints(ids.map(::EntityId), statusesOf(options))
            .entries
            .associate { [id, results] -> id.value to results }
            .toRecord(::resultsOf)
    }

    /**
     * Checks the statements [statementIds], such as `"Q42$…"`, against their properties' constraints, and
     * answers with what was found, by statement. A statement that does not exist is left out.
     */
    public fun checkStatementConstraints(
        statementIds: Array<String>,
        options: CheckConstraintsOptions? = null,
    ): Promise<Record<String, Array<ConstraintResult>>> = scope.promise {
        entities.checkStatementConstraints(statementIds.toList(), statusesOf(options)).toRecord(::resultsOf)
    }
}

private fun statusesOf(options: CheckConstraintsOptions?): Set<ClientConstraintStatus> =
    constraintStatusesOf(
        options?.statuses?.map { enumArgument<ClientConstraintStatus>("statuses", it.unsafeCast<String>()) }
    )

private fun resultsOf(results: List<ClientConstraintResult>): Array<ConstraintResult> =
    results.map(::ConstraintResult).toTypedArray()

/** What kind of entity [id] is from its prefix, as `Entity.type` says it. */
@JsExport
public fun entityKind(id: String): EntityKind = EntityId(id).kind.argumentName().unsafeCast<EntityKind>()

/** The kind [name] spells, as `Entity.type` spells it. */
private fun entityKindOf(name: String): EntityId.Kind = enumArgument("kind", name)

private fun EntityEdit.apply(options: EntityEditOptions) {
    options.labels?.let { labels = it.toMap() }
    options.descriptions?.let { descriptions = it.toMap() }
    options.aliases?.let { aliases = it.toMap().mapValues { [_, values] -> values.toList() } }
    options.siteLinks?.let { siteLinks = it.toMap().mapValues { [_, link] -> link.parsed() } }
    options.statements?.let { statements = statementsOf(it) }
    options.summary?.let { summary = it }
    options.bot?.let { bot = it }
    options.baseRevision?.let { baseRevision = it.toLong() }
    options.clear?.let { clear = it }
    options.lemmas?.let { lemmas = it.toMap() }
    options.lexemeLanguage?.let { lexemeLanguage = EntityId(it) }
    options.lexicalCategory?.let { lexicalCategory = EntityId(it) }
}

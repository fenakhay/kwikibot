package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.client.service.KwikibotDsl
import com.fenakhay.kwikibot.wikibase.entity.LanguageValue
import com.fenakhay.kwikibot.wikibase.entity.SiteLink
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Statement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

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
        val language = lexemeLanguage
        if (language != null) put("language", language.value)
        val category = lexicalCategory
        if (category != null) put("lexicalCategory", category.value)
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
 * One alias to add or to remove, as [change] says: `{language, value, add}` or `{language, value, remove}`.
 */
private fun aliasChange(language: String, alias: String, change: String): JsonObject = buildJsonObject {
    put("language", language)
    put("value", alias)
    put(change, "")
}

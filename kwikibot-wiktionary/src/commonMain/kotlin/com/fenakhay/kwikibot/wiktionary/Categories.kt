package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.polyglossa.Catalog
import com.fenakhay.polyglossa.Language

/**
 * How a categorization template names its categories, as `Module:utilities/templates` does for each of them.
 *
 * @property template the name the template is written with, such as `cln`.
 * @property aliases every name that calls it, [template] first, compared as MediaWiki compares template
 *   names.
 */
public enum class CategoryFormat(public val template: String, public val aliases: List<String>) {
    /** `{{cat|ga|Munster Irish}}`: the names as they are, `Category:Munster Irish`. */
    PLAIN("cat", listOf("cat", "categorize")),

    /** `{{cln|fr|nouns}}`: the language's name before each name, `Category:French nouns`. */
    LANGUAGE_NAME("cln", listOf("cln", "catlangname")),

    /** `{{C|fr|Food}}`: the language's code and a colon before each name, `Category:fr:Food`. */
    TOPIC("C", listOf("C", "topics", "top", "topic"));

    /**
     * The category [name] is for [language] in this format, without the `Category:` prefix. An etymology-only
     * language is named by the full language it belongs to, as Wiktionary names it.
     */
    public fun category(language: Language, name: String): String =
        when (this) {
            PLAIN -> name
            LANGUAGE_NAME -> "${language.full.name} $name"
            TOPIC -> "${language.full.code}:$name"
        }

    /** Formats by the template that calls them. */
    public companion object {
        /** The format [template] categorizes in, or `null` for a template that is not one of them. */
        public fun of(template: Template): CategoryFormat? = entries.firstOrNull { format ->
            format.aliases.any { template.title.matchesTemplate(it) }
        }

        private fun String.matchesTemplate(name: String): Boolean {
            val written = replace('_', ' ').trim()
            return written.isNotEmpty() &&
                written.first().uppercaseChar() == name.first().uppercaseChar() &&
                written.drop(1) == name.drop(1)
        }
    }
}

/**
 * One call of `{{cat}}`, `{{cln}}` or `{{C}}`: the categories a language section puts the page in by name.
 *
 * ```
 * cln(french, "nouns", "lemmas").categories  // [French nouns, French lemmas]
 * topic(french, "Food").toString()           // {{C|fr|Food}}
 * ```
 *
 * @property format how its names become categories.
 * @property languages the languages it categorizes for; the template takes several, as `{{C|en,fr|Food}}`.
 * @property names the names, as the template takes them: `nouns` for `Category:French nouns`.
 * @property sortKey the sort key for every category, `sort=`, or `null` for the language's own.
 * @property sortKeys a sort key for one name, as `sort2=` gives the second.
 * @property template the name the template is written with, such as `C` or `topics`.
 */
public class Categorization(
    public val format: CategoryFormat,
    public val languages: List<Language>,
    public val names: List<String>,
    public val sortKey: String? = null,
    public val sortKeys: Map<String, String> = emptyMap(),
    public val template: String = format.template,
) {
    init {
        require(languages.isNotEmpty()) { "a categorization needs a language" }
    }

    /** The categories it puts a page in, without the `Category:` prefix, for each language in turn. */
    public val categories: List<String>
        get() = languages.flatMap { language -> names.map { format.category(language, it) } }

    /** This categorization with [more] names after its own, leaving out the ones it has. */
    public fun plus(vararg more: String): Categorization =
        Categorization(format, languages, names + more.filter { it !in names }, sortKey, sortKeys, template)

    /** The template, as it is written on a page: `{{cln|fr|nouns|lemmas}}`. */
    public fun toWikitext(): String = buildString {
        append("{{").append(template).append('|').append(languages.joinToString(",") { it.code })
        names.forEach { append('|').append(it) }
        sortKey?.let { append("|sort=").append(it) }
        names.forEachIndexed { index, name ->
            sortKeys[name]?.let { append("|sort${index + 1}=").append(it) }
        }
        append("}}")
    }

    /** [toWikitext]. */
    override fun toString(): String = toWikitext()

    /** Reading categorizations from a page. */
    public companion object {
        /**
         * What [template] categorizes, or `null` when it is not `{{cat}}`, `{{cln}}` or `{{C}}` or one of
         * their other names, or names a language code [catalog] does not know.
         */
        public fun of(template: Template, catalog: Catalog = Catalog.BUNDLED): Categorization? {
            val format = CategoryFormat.of(template) ?: return null
            val codes = template.value("1").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val languages = codes.map { catalog[it] ?: return null }
            if (languages.isEmpty()) return null
            val positions =
                template.parameters.mapNotNull { it.key.toIntOrNull() }.filter { it > 1 }.distinct().sorted()
            val named = positions.mapNotNull { at ->
                template.value("$at")?.takeIf { it.isNotEmpty() }?.let { at to it }
            }
            val sortKeys =
                named.mapNotNull { [at, name] -> template.value("sort${at - 1}")?.let { name to it } }.toMap()
            return Categorization(
                format,
                languages,
                named.map { it.second },
                template.value("sort"),
                sortKeys,
                template.title,
            )
        }

        /** The categorizations in [code], nested ones included, in the order they are written. */
        public fun all(code: Markup, catalog: Catalog = Catalog.BUNDLED): List<Categorization> =
            code.templates().mapNotNull { of(it, catalog) }
    }
}

/** `{{cat|LANG|NAME…}}`: categories named as they are, sorted by [language]'s rules. */
public fun categorize(language: Language, vararg names: String): Categorization =
    Categorization(CategoryFormat.PLAIN, listOf(language), names.toList())

/** `{{cln|LANG|NAME…}}`: categories named after [language], as `nouns` for `Category:French nouns`. */
public fun cln(language: Language, vararg names: String): Categorization =
    Categorization(CategoryFormat.LANGUAGE_NAME, listOf(language), names.toList())

/** `{{C|LANG|TOPIC…}}`: topic categories of [language], as `Food` for `Category:fr:Food`. */
public fun topic(language: Language, vararg topics: String): Categorization =
    Categorization(CategoryFormat.TOPIC, listOf(language), topics.toList())

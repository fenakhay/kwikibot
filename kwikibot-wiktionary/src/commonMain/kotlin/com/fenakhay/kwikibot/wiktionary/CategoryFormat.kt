package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.node.Template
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

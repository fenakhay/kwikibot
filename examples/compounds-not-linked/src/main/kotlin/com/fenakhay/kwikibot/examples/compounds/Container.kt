package com.fenakhay.kwikibot.examples.compounds

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.TextNode

/**
 * The contents of a derived terms section, however they were written.
 *
 * A list may be a `{{col}}` template, a bullet list, or nothing at all. All three are read into the same
 * shape so the section can be re-emitted as a single column template.
 */
public data class Container(
    /** How the list was written, which decides how it is written back. */
    val kind: Kind,
    /** The terms in it, in the order they appeared. */
    val entries: List<Entry> = emptyList(),
    /** Template parameters that are not terms, kept so the template rebuilds. */
    val namedParams: List<Pair<String, String>> = emptyList(),
    /** The language code the template was given, when it carried one. */
    val lang: String? = null,
) {
    /** The forms a derived-terms list is written in. */
    public enum class Kind {
        /** A column template, which is what most entries use. */
        TEMPLATE,

        /** A plain bulleted list. */
        BULLETS,

        /** A section with no list in it yet. */
        EMPTY,
    }

    /** Whether the template says its order is deliberate and must not be disturbed. */
    public val sortingDisabled: Boolean
        get() = namedParams.any { [name, value] ->
            name.trim().lowercase() == "sort" && value.trim().lowercase() in SORT_OFF
        }

    private companion object {
        val SORT_OFF = setOf("0", "n", "no", "false")
    }
}

/** The wikicode of a term list, for callers that want the nodes rather than the text. */
internal fun Container.toMarkup(lang: String): Markup = Wikitext.parse(Containers.render(lang, entries, this))

internal fun textOf(nodes: List<Node>): String =
    nodes.joinToString("") { (it as? TextNode)?.text ?: it.serialize() }

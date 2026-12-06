package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.kwikibot.wikitext.ops.outline

/**
 * A new section's text: its heading at [level] with [title], then [content] under it, a blank line between
 * them when [content] starts with a heading of its own.
 */
internal fun sectionText(title: String, level: Int, content: String): String {
    val marks = "=".repeat(level)
    val body = content.trim('\n').trimEnd()
    return "$marks$title$marks\n" +
        when {
            body.isEmpty() -> ""
            body.startsWith("=") -> "\n$body\n"
            else -> "$body\n"
        }
}

/**
 * This section with [text], a whole section, added as its child at [index], every other byte as it was: the
 * new section goes before the child at [index], or after the last one with a blank line before it.
 */
internal fun Section.withChildText(index: Int, text: String): Section {
    val head = heading?.serialize().orEmpty() + nodes.joinToString("") { it.serialize() }
    val written =
        if (index < subsections.size) {
            head +
                subsections.take(index).joinToString("") { it.serialize() } +
                text.trimEnd() +
                "\n\n" +
                subsections.drop(index).joinToString("") { it.serialize() }
        } else {
            val all = serialize()
            val before = all.trimEnd()
            val ending = all.substring(before.length).ifEmpty { "\n" }
            before + (if (before.isEmpty()) "" else "\n\n") + text.trimEnd() + ending
        }
    return reparsed(written)
}

/**
 * This section with [text] added as a line at its very end, after its last subsection, before blank lines.
 */
internal fun Section.withLastLine(text: String): Section {
    val all = serialize()
    val before = all.trimEnd()
    return reparsed(before + "\n" + text + all.substring(before.length).ifEmpty { "\n" })
}

/** [written], this section's new text, read back as a section of the same kind. */
private fun Section.reparsed(written: String): Section {
    val outline = Wikitext.parse(written).outline()
    return if (heading == null) outline else outline.subsections.single()
}

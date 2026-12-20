package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.CHANGES
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.EDITS
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.NOTHING
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.OUTCOME
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.PAGE
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.REVISION
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.SUMMARY

/**
 * The report as MediaWiki markup.
 *
 * Nothing taken from the run is written as markup. Titles become links only when they are titles MediaWiki
 * could link to, with the characters it would read as markup written as character references, and are shown
 * through `<nowiki>`; summaries and reasons are shown through `<nowiki>` too, so none of them can open or
 * close a table, a link, a template or a list, or sign the page when it is saved. Diffs go in
 * `<syntaxhighlight>`, with any closing tag inside them broken by a zero-width space.
 */
internal fun ReportContent.wikitext(): String = buildString {
    appendLine("== ${nowiki(heading)} ==")
    appendLine("{| class=\"wikitable\"")
    appendLine("! " + tally.joinToString(" !! ") { it.first })
    appendLine("|-")
    appendLine("| " + tally.joinToString(" || ") { it.second })
    appendLine("|}")
    stop?.let { appendLine(it) }
    if (isEmpty) appendLine(NOTHING)

    if (edits.isNotEmpty()) {
        appendLine()
        appendLine("=== $EDITS ===")
        appendLine("{| class=\"wikitable sortable\"")
        appendLine("! $PAGE !! $OUTCOME !! $SUMMARY !! $REVISION")
        for (row in edits) {
            appendLine("|-")
            appendLine("| ${wikiTitle(row.title)}")
            appendLine("| ${ReportContent.outcome(row)}")
            appendLine("| ${nowiki(row.text)}")
            val revision = row.revision
            appendLine("| ${if (revision == null) NO_REVISION else "[[Special:Diff/$revision|$revision]]"}")
        }
        appendLine("|}")
    }

    if (shown.isNotEmpty() || unshown.isNotEmpty()) wikitextChanges(this@wikitext)

    for ([heading, rows] in leftAlone) {
        appendLine()
        appendLine("=== $heading ===")
        for (row in rows) appendLine("* ${wikiTitle(row.title)}: ${nowiki(row.text)}")
    }
}

private fun StringBuilder.wikitextChanges(content: ReportContent) {
    appendLine()
    appendLine("=== $CHANGES ===")
    for (shown in content.shown) {
        appendLine("==== ${wikiTitle(shown.row.title)} ====")
        when (val change = shown.change) {
            is Change.Diff -> highlighted("diff", change.text)
            is Change.Section -> {
                appendLine(nowiki(change.label))
                highlighted("text", change.text)
            }
        }
    }
    if (content.unshown.isNotEmpty()) {
        appendLine(ReportContent.unshownLead(content.unshown.size))
        for (row in content.unshown) appendLine("* ${wikiTitle(row.title)}")
    }
}

internal fun StringBuilder.highlighted(language: String, text: String) {
    appendLine("<syntaxhighlight lang=\"$language\">")
    appendLine(text.replace(CLOSING_HIGHLIGHT) { "<$ZERO_WIDTH_SPACE/${it.groupValues[1]}" })
    appendLine("</syntaxhighlight>")
}

/**
 * [title] as a link to its page, shown as plain text, or as plain text alone when MediaWiki could not link to
 * it: when it holds a character no title may hold, a percent-escape or a signature, or starts with a colon.
 *
 * The link starts with a colon, so a category is linked to rather than joined and a file is linked to rather
 * than shown. In its target, `&`, `'` and `_` are character references, which MediaWiki reads back as the
 * characters before it looks the page up, so an entity, a run of quotes or a behaviour switch such as
 * `__NOTOC__` in a title stays part of the title.
 */
internal fun wikiTitle(title: String): String {
    val linkable =
        title.isNotBlank() &&
            !title.startsWith(':') &&
            title.none { it in UNLINKABLE || it < ' ' || it == DELETE } &&
            "~~~" !in title &&
            !PERCENT_ESCAPE.containsMatchIn(title)
    if (!linkable) return nowiki(title)
    val target = title.replace("&", "&amp;").replace("'", "&#39;").replace("_", "&#95;")
    return "[[:$target|${nowiki(title)}]]"
}

/**
 * [text] on one line as text MediaWiki shows as it is: inside `<nowiki>`, with `&` and `<` as character
 * references, so neither an entity nor a closing `</nowiki>` in it is read as one.
 */
internal fun nowiki(text: String): String =
    "<nowiki>" + flattened(text).replace("&", "&amp;").replace("<", "&lt;") + "</nowiki>"

/** [text] with its line breaks and other control characters as spaces, for a table cell or a list item. */
internal fun flattened(text: String): String =
    buildString(text.length) {
        for (char in text) append(if (char < ' ' || char == DELETE) ' ' else char)
    }

private val UNLINKABLE = "#<>[]{}|\uFFFD".toSet()
private val PERCENT_ESCAPE = Regex("%[0-9A-Fa-f]{2}")
private val CLOSING_HIGHLIGHT = Regex("</(syntaxhighlight)", RegexOption.IGNORE_CASE)
private const val ZERO_WIDTH_SPACE = '\u200B'
private const val DELETE = '\u007F'

/** What the revision column says for an edit not saved. */
internal const val NO_REVISION = "—"

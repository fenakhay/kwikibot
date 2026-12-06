package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.CHANGES
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.EDITS
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.NOTHING
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.OUTCOME
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.PAGE
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.REVISION
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.SUMMARY

/**
 * The report as Markdown.
 *
 * Titles, summaries and reasons are written on one line with every character Markdown could read as markup
 * escaped by a backslash, so none of them can end a table cell, start a list or a heading, open a link, or be
 * taken for HTML. Diffs go in fenced blocks whose fence is longer than any run of backticks in them.
 */
internal fun ReportContent.markdown(): String = buildString {
    appendLine("# ${markdownText(heading)}")
    appendLine()
    appendLine(tally.joinToString(" | ", "| ", " |") { it.first })
    appendLine(tally.joinToString(" | ", "| ", " |") { "---:" })
    appendLine(tally.joinToString(" | ", "| ", " |") { it.second })
    stop?.let {
        appendLine()
        appendLine(it)
    }
    if (isEmpty) {
        appendLine()
        appendLine(NOTHING)
    }

    if (edits.isNotEmpty()) {
        appendLine()
        appendLine("## $EDITS")
        appendLine()
        appendLine("| $PAGE | $OUTCOME | $SUMMARY | $REVISION |")
        appendLine("| --- | --- | --- | ---: |")
        for (row in edits) {
            val cells =
                listOf(
                    markdownText(row.title),
                    ReportContent.outcome(row),
                    markdownText(row.text),
                    row.revision?.toString() ?: NO_REVISION,
                )
            appendLine(cells.joinToString(" | ", "| ", " |"))
        }
    }

    if (shown.isNotEmpty() || unshown.isNotEmpty()) markdownChanges(this@markdown)

    for ([heading, rows] in leftAlone) {
        appendLine()
        appendLine("## $heading")
        appendLine()
        for (row in rows) appendLine("- ${markdownText(row.title)}: ${markdownText(row.text)}")
    }
}

private fun StringBuilder.markdownChanges(content: ReportContent) {
    appendLine()
    appendLine("## $CHANGES")
    for (shown in content.shown) {
        appendLine()
        appendLine("### ${markdownText(shown.row.title)}")
        appendLine()
        when (val change = shown.change) {
            is Change.Diff -> fenced("diff", change.text)
            is Change.Section -> {
                appendLine(markdownText(change.label))
                appendLine()
                fenced("", change.text)
            }
        }
    }
    if (content.unshown.isNotEmpty()) {
        appendLine()
        appendLine(ReportContent.unshownLead(content.unshown.size))
        appendLine()
        for (row in content.unshown) appendLine("- ${markdownText(row.title)}")
    }
}

/** [text] in a fenced block, its fence longer than any run of backticks in it, and three at least. */
internal fun StringBuilder.fenced(language: String, text: String) {
    val longest = BACKTICKS.findAll(text).maxOfOrNull { it.value.length } ?: 0
    val fence = "`".repeat(maxOf(MIN_FENCE, longest + 1))
    appendLine("$fence$language")
    appendLine(text)
    appendLine(fence)
}

/**
 * [text] on one line as Markdown shows it as it is: every ASCII punctuation character that Markdown or the
 * flavours GitHub and GitLab render give a meaning escaped by a backslash, the backslash first.
 */
internal fun markdownText(text: String): String =
    buildString(text.length) {
        for (char in flattened(text)) {
            if (char in MARKDOWN_SPECIAL) append('\\')
            append(char)
        }
    }

private const val MARKDOWN_SPECIAL = "\\`*_[]()<>#+-.!|~&\$@%"
private val BACKTICKS = Regex("`+")
private const val MIN_FENCE = 3

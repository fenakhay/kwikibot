package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.CHANGES
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.EDITS
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.NOTHING
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.OUTCOME
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.PAGE
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.REVISION
import com.fenakhay.kwikibot.bot.run.ReportContent.Companion.SUMMARY

/**
 * The report as one HTML document, its styles inside it and nothing to fetch or run.
 *
 * Every piece of text, the run's and the report's own, is escaped, quotes included, so none of it can be read
 * as a tag or end an attribute. A diff's lines are coloured as added, removed, context and hunk headers, in
 * colours for a light page and for a dark one.
 */
internal fun ReportContent.html(): String = buildString {
    appendLine("<!DOCTYPE html>")
    appendLine("<html lang=\"en\">")
    appendLine("<head>")
    appendLine("<meta charset=\"utf-8\">")
    appendLine("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
    appendLine("<title>${html(heading)}</title>")
    appendLine("<style>")
    appendLine(STYLE)
    appendLine("</style>")
    appendLine("</head>")
    appendLine("<body>")
    appendLine("<h1>${html(heading)}</h1>")
    appendLine("<table class=\"counts\">")
    appendLine("<tr>${tally.joinToString("") { "<th>${html(it.first)}</th>" }}</tr>")
    appendLine("<tr>${tally.joinToString("") { "<td>${html(it.second)}</td>" }}</tr>")
    appendLine("</table>")
    stop?.let { appendLine("<p>${html(it)}</p>") }
    if (isEmpty) appendLine("<p>${html(NOTHING)}</p>")

    if (edits.isNotEmpty()) htmlEdits(edits)
    if (shown.isNotEmpty() || unshown.isNotEmpty()) htmlChanges(this@html)

    for ([heading, rows] in leftAlone) {
        appendLine("<h2>${html(heading)}</h2>")
        appendLine("<ul>")
        for (row in rows) appendLine("<li>${html(row.title)}: ${html(flattened(row.text))}</li>")
        appendLine("</ul>")
    }
    appendLine("</body>")
    appendLine("</html>")
}

private fun StringBuilder.htmlEdits(edits: List<Row>) {
    appendLine("<h2>${html(EDITS)}</h2>")
    appendLine("<table>")
    appendLine(
        "<tr>${listOf(PAGE, OUTCOME, SUMMARY, REVISION).joinToString("") { "<th>${html(it)}</th>" }}</tr>"
    )
    for (row in edits) {
        val cells =
            listOf(
                row.title,
                ReportContent.outcome(row),
                flattened(row.text),
                row.revision?.toString() ?: NO_REVISION,
            )
        appendLine("<tr>${cells.joinToString("") { "<td>${html(it)}</td>" }}</tr>")
    }
    appendLine("</table>")
}

private fun StringBuilder.htmlChanges(content: ReportContent) {
    appendLine("<h2>${html(CHANGES)}</h2>")
    for (shown in content.shown) {
        appendLine("<h3>${html(shown.row.title)}</h3>")
        when (val change = shown.change) {
            is Change.Diff -> {
                val lines =
                    change.text.lines().withIndex().joinToString("\n") { [index, line] ->
                        "<span class=\"${lineClass(index, line)}\">${html(line)}</span>"
                    }
                appendLine("<pre class=\"diff\">$lines</pre>")
            }
            is Change.Section -> {
                appendLine("<p>${html(change.label)}</p>")
                appendLine("<pre class=\"text\">${html(change.text)}</pre>")
            }
        }
    }
    if (content.unshown.isNotEmpty()) {
        appendLine("<p>${html(ReportContent.unshownLead(content.unshown.size))}</p>")
        appendLine("<ul>")
        for (row in content.unshown) appendLine("<li>${html(row.title)}</li>")
        appendLine("</ul>")
    }
}

/** How the line at [index] of a unified diff is coloured: its first two lines name the files. */
private fun lineClass(index: Int, line: String): String =
    when {
        index < FILE_LINES -> "file"
        line.startsWith('+') -> "add"
        line.startsWith('-') -> "del"
        line.startsWith('@') -> "hunk"
        else -> "context"
    }

/** [text] with the five characters HTML gives a meaning to, in text or in an attribute, as references. */
internal fun html(text: String): String =
    buildString(text.length) {
        for (char in text) {
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(char)
            }
        }
    }

private const val FILE_LINES = 2

private val STYLE =
    """
    :root {
      color-scheme: light dark;
      --text: #1f2328; --page: #ffffff; --muted: #59636e; --rule: #d1d9e0;
      --add: #dafbe1; --add-text: #116329; --del: #ffebe9; --del-text: #82071e;
      --hunk: #ddf4ff; --hunk-text: #0550ae;
    }
    @media (prefers-color-scheme: dark) {
      :root {
        --text: #e6edf3; --page: #0d1117; --muted: #9198a1; --rule: #3d444d;
        --add: #12261e; --add-text: #7ee787; --del: #25171c; --del-text: #ffa198;
        --hunk: #121d2f; --hunk-text: #79c0ff;
      }
    }
    body {
      margin: 2rem auto; max-width: 72rem; padding: 0 1rem;
      font: 15px/1.5 system-ui, sans-serif; color: var(--text); background: var(--page);
    }
    table { border-collapse: collapse; margin: 1rem 0; }
    th, td { border: 1px solid var(--rule); padding: 0.3rem 0.6rem; text-align: left; vertical-align: top; }
    table.counts td { text-align: right; }
    pre {
      overflow-x: auto; border: 1px solid var(--rule); padding: 0.5rem 0;
      font: 13px/1.45 ui-monospace, monospace;
    }
    pre.text { padding: 0.5rem 0.75rem; white-space: pre-wrap; }
    pre span { display: inline-block; box-sizing: border-box; min-width: 100%; padding: 0 0.75rem; }
    .file { color: var(--muted); font-weight: 600; }
    .add { background: var(--add); color: var(--add-text); }
    .del { background: var(--del); color: var(--del-text); }
    .hunk { background: var(--hunk); color: var(--hunk-text); }
    """
        .trimIndent()

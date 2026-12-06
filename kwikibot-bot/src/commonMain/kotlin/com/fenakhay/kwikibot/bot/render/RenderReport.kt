package com.fenakhay.kwikibot.bot.render

import com.fenakhay.kwikibot.bot.run.ReportFormat
import com.fenakhay.kwikibot.bot.run.fenced
import com.fenakhay.kwikibot.bot.run.highlighted
import com.fenakhay.kwikibot.bot.run.html
import com.fenakhay.kwikibot.bot.run.markdownText
import com.fenakhay.kwikibot.bot.run.nowiki
import com.fenakhay.kwikibot.bot.run.wikiTitle
import com.fenakhay.kwikibot.model.title.NamespaceMap

/**
 * A report of a [RenderComparison] over [compared] pages, in [format]: how many render differently, the pages
 * a sandboxed module breaks first, then each page that changed, with its categories, its errors, its Lua time
 * and the diff of its HTML.
 *
 * Titles, errors and HTML from the wiki are escaped for the format, so a page cannot inject markup into the
 * report.
 */
public fun renderReport(
    differences: List<RenderDifference>,
    compared: Int,
    format: ReportFormat,
    namespaces: NamespaceMap = NamespaceMap.CANONICAL,
): String {
    val changed = differences.filter { it.changed || it.broken || it.errorsRemoved.isNotEmpty() }
    val writer =
        when (format) {
            ReportFormat.WIKITEXT -> Writer.Wikitext
            ReportFormat.MARKDOWN -> Writer.Markdown
            ReportFormat.HTML -> Writer.Html
        }
    return buildString {
        writer.heading(this, 1, "Render comparison")
        writer.line(this, renderSummary(differences, compared))
        val broken = changed.filter { it.broken }
        if (broken.isNotEmpty()) {
            writer.heading(this, 2, "New errors")
            for (page in broken) {
                writer.item(
                    this,
                    writer.title(namespaces.format(page.ref.title)) +
                        ": " +
                        writer.text(page.errorsAdded.joinToString("; ")),
                )
            }
        }
        if (changed.isNotEmpty()) writer.heading(this, 2, "Pages that render differently")
        for (page in changed) page(this, writer, page, namespaces)
        writer.end(this)
    }
}

/** One line on what a [RenderComparison] over [compared] pages found. */
public fun renderSummary(differences: List<RenderDifference>, compared: Int): String {
    val changed = differences.count { it.changed }
    val broken = differences.count { it.broken }
    val fixed = differences.count { it.errorsRemoved.isNotEmpty() }
    val categories = differences.count {
        it.categoriesAdded.isNotEmpty() || it.categoriesRemoved.isNotEmpty()
    }
    return "Compared $compared pages: $changed render differently, $broken get new errors, " +
        "$fixed lose errors, $categories change categories."
}

private fun page(out: StringBuilder, writer: Writer, page: RenderDifference, namespaces: NamespaceMap) {
    writer.heading(out, PAGE_HEADING, namespaces.format(page.ref.title))
    fun list(label: String, items: List<String>) {
        if (items.isNotEmpty()) writer.item(out, "$label: " + writer.text(items.joinToString("; ")))
    }
    list("Categories added", page.categoriesAdded)
    list("Categories removed", page.categoriesRemoved)
    list("Errors added", page.errorsAdded)
    list("Errors removed", page.errorsRemoved)
    if (page.luaTimeBefore != null || page.luaTimeAfter != null) {
        writer.item(out, "Lua time: ${page.luaTimeBefore ?: "?"} → ${page.luaTimeAfter ?: "?"}")
    }
    if (page.diff.isNotEmpty()) writer.diff(out, page.diff)
}

/** How each format writes the pieces of a report. */
private sealed class Writer {
    abstract fun heading(out: StringBuilder, level: Int, text: String)

    abstract fun line(out: StringBuilder, text: String)

    abstract fun item(out: StringBuilder, markup: String)

    abstract fun diff(out: StringBuilder, diff: String)

    abstract fun text(text: String): String

    abstract fun title(title: String): String

    open fun end(out: StringBuilder) {}

    object Wikitext : Writer() {
        override fun heading(out: StringBuilder, level: Int, text: String) {
            val marks = "=".repeat(level + 1)
            out.appendLine("$marks ${nowiki(text)} $marks")
        }

        override fun line(out: StringBuilder, text: String) {
            out.appendLine(nowiki(text)).appendLine()
        }

        override fun item(out: StringBuilder, markup: String) {
            out.appendLine("* $markup")
        }

        override fun diff(out: StringBuilder, diff: String) = out.highlighted("diff", diff)

        override fun text(text: String): String = nowiki(text)

        override fun title(title: String): String = wikiTitle(title)
    }

    object Markdown : Writer() {
        override fun heading(out: StringBuilder, level: Int, text: String) {
            out.appendLine("${"#".repeat(level)} ${markdownText(text)}").appendLine()
        }

        override fun line(out: StringBuilder, text: String) {
            out.appendLine(markdownText(text)).appendLine()
        }

        override fun item(out: StringBuilder, markup: String) {
            out.appendLine("- $markup")
        }

        override fun diff(out: StringBuilder, diff: String) {
            out.appendLine()
            out.fenced("diff", diff)
            out.appendLine()
        }

        override fun text(text: String): String = markdownText(text)

        override fun title(title: String): String = markdownText(title)
    }

    object Html : Writer() {
        override fun heading(out: StringBuilder, level: Int, text: String) {
            if (out.isEmpty())
                out.appendLine("<!doctype html><meta charset=\"utf-8\"><title>Render comparison</title>")
            out.appendLine("<h$level>${html(text)}</h$level>")
        }

        override fun line(out: StringBuilder, text: String) {
            out.appendLine("<p>${html(text)}</p>")
        }

        override fun item(out: StringBuilder, markup: String) {
            out.appendLine("<p>$markup</p>")
        }

        override fun diff(out: StringBuilder, diff: String) {
            out.appendLine("<pre>${html(diff)}</pre>")
        }

        override fun text(text: String): String = html(text)

        override fun title(title: String): String = html(title)
    }
}

private const val PAGE_HEADING = 3

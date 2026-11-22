package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceInfo
import com.fenakhay.kwikibot.model.title.NamespaceMap
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

/** What a report keeps of the outcomes it is given, and in what order. */
class RunReportTest {

    private fun pending(title: String, text: String = "new $title") =
        PageOutcome.Pending(page(title), Edit(text, "summary of $title"), "old $title")

    @Test
    fun `pages are in the order of their titles whatever order they finished in`() {
        val report = RunReport(ReportFormat.MARKDOWN)
        listOf("c", "a", "b").forEach { report.record(pending(it)) }

        val text = report.text()

        listOf("| a |", "| b |", "| c |").map(text::indexOf).zipWithNext().all { [a, b] ->
            a in 0..<b
        } shouldBe true
        listOf("### a", "### b", "### c").map(text::indexOf).zipWithNext().all { [a, b] ->
            a in 0..<b
        } shouldBe true
    }

    @Test
    fun `the first titles get a diff up to the limit and the rest are listed by title`() {
        val report = RunReport(ReportFormat.MARKDOWN, maxDiffs = 2)
        listOf("d", "b", "c", "a").forEach { report.record(pending(it)) }

        val text = report.text()

        text shouldContain "### a"
        text shouldContain "### b"
        text shouldNotContain "### c"
        text shouldNotContain "+new c"
        text shouldContain "2 more pages changed, not shown here:\n\n- c\n- d\n"
    }

    @Test
    fun `a limit of no diffs lists every changed page by title`() {
        val report = RunReport(ReportFormat.WIKITEXT, maxDiffs = 0)
        report.record(pending("a"))

        val text = report.text()

        text shouldNotContain "<syntaxhighlight"
        text shouldContain "1 more page changed, not shown here:\n* [[:a|<nowiki>a</nowiki>]]\n"
    }

    @Test
    fun `a saved page links to its revision in wikitext and shows its number elsewhere`() {
        val saved = PageOutcome.Saved(page("Etna"), RevisionId(4567), RevisionId(4566), Edit("b", "s"), "a")

        fun text(format: ReportFormat) = RunReport(format).apply { record(saved) }.text()

        text(ReportFormat.WIKITEXT) shouldContain
            "| saved\n| <nowiki>s</nowiki>\n| [[Special:Diff/4567|4567]]\n"
        text(ReportFormat.MARKDOWN) shouldContain "| Etna | saved | s | 4567 |"
        text(ReportFormat.HTML) shouldContain "<td>saved</td><td>s</td><td>4567</td>"
        text(ReportFormat.MARKDOWN) shouldNotContain "http"
    }

    @Test
    fun `an empty run is its counts and a line saying nothing happened`() {
        RunReport(ReportFormat.WIKITEXT).text() shouldBe
            """
            == <nowiki>Run report</nowiki> ==
            {| class="wikitable"
            ! Pages handled !! Saved !! Would change !! Skipped !! Refused !! Failed
            |-
            | 0 || 0 || 0 || 0 || 0 || 0
            |}
            No page was edited, skipped, refused or failed.
            """
                .trimIndent() + "\n"
        RunReport(ReportFormat.MARKDOWN).text() shouldContain
            "| 0 | 0 | 0 | 0 | 0 | 0 |\n\nNo page was edited"
        RunReport(ReportFormat.HTML).text() shouldContain
            "<p>No page was edited, skipped, refused or failed.</p>"
        RunReport(ReportFormat.HTML).text() shouldNotContain "<h2>"
    }

    @Test
    fun `the counts of a finished run take the place of those of its outcomes`() {
        val report = RunReport(ReportFormat.MARKDOWN)
        report.record(pending("a"))
        report.text() shouldContain "| 1 | 0 | 1 | 0 | 0 | 0 |"

        report.finish(
            BotReport(
                processed = 2500,
                pending = 1,
                stopped = true,
                stopReason = StopReason.READ_ONLY,
                resumed = 7,
            )
        )

        report.text() shouldContain
            "| Pages handled | Saved | Would change | Skipped | Refused | Failed | Resumed |"
        report.text() shouldContain "| 2,500 | 0 | 1 | 0 | 0 | 0 | 7 |"
        report.text() shouldContain "\nThe run stopped early: read-only.\n"
    }

    @Test
    fun `a section edit is shown as the new text of its section`() {
        val report = RunReport(ReportFormat.MARKDOWN)
        report.record(
            PageOutcome.Pending(page("a"), Edit("==Usage==\nrare", "s", section = "3"), "whole page")
        )
        report.record(PageOutcome.Pending(page("b"), Edit("a note", "Note", section = "new"), "whole page"))

        val text = report.text()

        text shouldContain "### a\n\nThe new text of section 3:\n\n```\n==Usage==\nrare\n```\n"
        text shouldContain "### b\n\nA new section:\n\n```\na note\n```\n"
        text shouldNotContain "whole page"
    }

    @Test
    fun `an edit with nothing to show has its line in the table and no diff`() {
        val report = RunReport(ReportFormat.MARKDOWN)
        report.record(PageOutcome.Saved(page("a"), RevisionId(2)))
        report.record(PageOutcome.Pending(page("b"), Edit("same", "s"), "same"))
        report.record(PageOutcome.Saved(page("c"), RevisionId(3), edit = Edit("created", "new page")))

        val text = report.text()

        text shouldContain "| a | saved |  | 2 |"
        text shouldContain "| b | would change | s | — |"
        text shouldNotContain "### a"
        text shouldNotContain "### b"
        text shouldContain "### c\n\n```diff\n--- old/c\n+++ new/c\n@@ -1,1 +1,1 @@\n-\n+created\n```"
        text shouldNotContain "more page"
    }

    @Test
    fun `outcomes given from many threads at once are all kept`() = runTest {
        val report = RunReport(ReportFormat.MARKDOWN, maxDiffs = 5)

        withContext(Dispatchers.Default) {
            coroutineScope {
                repeat(PAGES) { index -> launch { report.record(pending("p${index + 1000}")) } }
            }
        }

        val text = report.text()
        text shouldContain "| ${PAGES} | 0 | ${PAGES} | 0 | 0 | 0 |"
        (1000..<1000 + PAGES).all { "| p$it | would change |" in text } shouldBe true
        text shouldContain "### p1004"
        text shouldNotContain "### p1005"
        text shouldContain "${PAGES - 5} more pages changed"
    }

    @Test
    fun `a report is written to a file in place of what it held`() {
        val file = Path(temporaryDirectory("kwikibot-report"), "reports", "trial.md")
        val report = RunReport(ReportFormat.MARKDOWN)

        report.write(file)
        report.record(PageOutcome.Skipped(page("a"), "nothing to do"))
        report.write(file)

        file.readText() shouldBe report.text()
        file.readText() shouldContain "- a: nothing to do"
    }

    @Test
    fun `a page outside the main namespace is named with its prefix`() {
        val namespaces =
            NamespaceMap(NamespaceMap.CANONICAL.all + NamespaceInfo(Namespace(100), "Appendix", "Appendix"))
        val report = RunReport(ReportFormat.WIKITEXT, namespaces = namespaces)
        report.record(PageOutcome.Skipped(page("Roots", Namespace(100)), "no roots"))
        RunReport(ReportFormat.MARKDOWN)
            .apply { record(PageOutcome.Missing(page("l", Namespace.TEMPLATE))) }
            .text() shouldContain "- Template:l: page does not exist"

        report.text() shouldContain
            "* [[:Appendix:Roots|<nowiki>Appendix:Roots</nowiki>]]: <nowiki>no roots</nowiki>"
    }

    @Test
    fun `a failure that says nothing is named by what it is`() {
        val report = RunReport(ReportFormat.MARKDOWN)
        report.record(PageOutcome.Failed(page("a"), IllegalStateException()))
        report.record(PageOutcome.Failed(page("b"), IllegalStateException(" ")))

        report.text() shouldContain "- a: " + markdownText(IllegalStateException().toString())
        report.text() shouldContain "- b: " + markdownText(IllegalStateException(" ").toString())
    }

    @Test
    fun `a limit or a context below none is refused`() {
        assertFailsWith<IllegalArgumentException> { RunReport(ReportFormat.HTML, maxDiffs = -1) }
            .message shouldBe "a report shows no diffs or some, not -1"
        assertFailsWith<IllegalArgumentException> { RunReport(ReportFormat.HTML, context = -2) }
            .message shouldBe "a diff shows no context or some, not -2 lines"
    }

    @Test
    fun `the format of a file is told by its extension`() {
        listOf(
                "trial.wiki" to ReportFormat.WIKITEXT,
                "trial.TXT" to ReportFormat.WIKITEXT,
                "reports/trial.md" to ReportFormat.MARKDOWN,
                "trial.html" to ReportFormat.HTML,
                "trial.Htm" to ReportFormat.HTML,
                "trial.pdf" to null,
                "trial" to null,
                "md" to null,
            )
            .forEach { [name, format] -> ReportFormat.forFile(name) shouldBe format }
    }

    private companion object {
        const val PAGES = 200
    }
}

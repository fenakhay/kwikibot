package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.edit.EditOutcome
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** Reports of runs that stopped, that show no diff, that only went wrong, and new sections with headings. */
class RunReportCornersTest {

    private fun pending(title: String) = PageOutcome.Pending(page(title), Edit("new $title", "s"), "old")

    @Test
    fun `a run that stopped early says so in wikitext and in html`() {
        fun text(format: ReportFormat) =
            RunReport(format)
                .apply { finish(BotReport(stopped = true, stopReason = StopReason.READ_ONLY)) }
                .text()

        text(ReportFormat.WIKITEXT) shouldContain "\nThe run stopped early: read-only.\n"
        text(ReportFormat.HTML) shouldContain "<p>The run stopped early: read-only.</p>"
    }

    @Test
    fun `a reason given for a run that did not stop is not told`() {
        val report =
            RunReport(ReportFormat.MARKDOWN).apply { finish(BotReport(stopReason = StopReason.POLICY)) }

        report.text() shouldNotContain "stopped early"
    }

    @Test
    fun `a report that shows no diff lists the changed pages by title in markdown and in html`() {
        fun text(format: ReportFormat) =
            RunReport(format, maxDiffs = 0).apply { record(pending("Etna")) }.text()

        text(ReportFormat.MARKDOWN) shouldContain "1 more page changed, not shown here:\n\n- Etna\n"
        text(ReportFormat.HTML) shouldContain
            "<p>1 more page changed, not shown here:</p>\n<ul>\n<li>Etna</li>\n</ul>"
    }

    @Test
    fun `a new section with a heading is shown under it`() {
        val report = RunReport(ReportFormat.MARKDOWN)
        report.record(
            PageOutcome.Pending(
                page("a"),
                Edit("a note", "Note", section = "new", sectionTitle = "Notes"),
                "",
            )
        )

        report.text() shouldContain "A new section, Notes:"
    }

    @Test
    fun `a run whose only pages were refused or failed still lists them`() {
        val refused =
            PageOutcome.Refused(page("Krakatoa"), EditOutcome.Protected(page("Krakatoa"), "protected"))
        val failed = PageOutcome.Failed(page("Pelée"), IllegalStateException("timed out"))

        val onlyRefused = RunReport(ReportFormat.MARKDOWN).apply { record(refused) }.text()
        val onlyFailed = RunReport(ReportFormat.MARKDOWN).apply { record(failed) }.text()

        onlyRefused shouldNotContain ReportContent.NOTHING
        onlyRefused shouldContain "Krakatoa"
        onlyFailed shouldNotContain ReportContent.NOTHING
        onlyFailed shouldContain "timed out"
    }

    @Test
    fun `a fence is longer than the longest run of backticks wherever that run comes`() {
        buildString { fenced("diff", "````a` b") } shouldBe "`````diff\n````a` b\n`````\n"
        buildString { fenced("diff", "plain") } shouldBe "```diff\nplain\n```\n"
    }
}

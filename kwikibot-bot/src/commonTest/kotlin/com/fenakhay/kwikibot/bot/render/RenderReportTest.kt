package com.fenakhay.kwikibot.bot.render

import com.fenakhay.kwikibot.bot.run.ReportFormat
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds

/** What a render comparison's report says of pages that changed in only one way, or not at all. */
class RenderReportTest {

    private fun page(
        title: String,
        categoriesAdded: List<String> = emptyList(),
        categoriesRemoved: List<String> = emptyList(),
        errorsAdded: List<String> = emptyList(),
        errorsRemoved: List<String> = emptyList(),
        diff: String = "",
        before: Int? = null,
        after: Int? = null,
    ) =
        RenderDifference(
            ref = PageRef(WikiId("testwiki"), Title.Local(Namespace.MAIN, title)),
            categoriesAdded = categoriesAdded,
            categoriesRemoved = categoriesRemoved,
            errorsAdded = errorsAdded,
            errorsRemoved = errorsRemoved,
            diff = diff,
            luaTimeBefore = before?.milliseconds,
            luaTimeAfter = after?.milliseconds,
        )

    @Test
    fun `a page changes when its HTML or either list of categories does`() {
        page("Same").changed shouldBe false
        page("Diffed", diff = "-a\n+b").changed shouldBe true
        page("Added", categoriesAdded = listOf("Rocks")).changed shouldBe true
        page("Removed", categoriesRemoved = listOf("Rocks")).changed shouldBe true
    }

    @Test
    fun `pages that render the same are counted but given no section`() {
        val report = renderReport(listOf(page("Same")), compared = 1, ReportFormat.MARKDOWN)

        report shouldContain "Compared 1 pages: 0 render differently, 0 get new errors, 0 lose errors"
        report shouldNotContain "Pages that render differently"
        report shouldNotContain "New errors"
    }

    @Test
    fun `a page whose only change is an error it gets or loses still has its section`() {
        val broken = page("Broken", errorsAdded = listOf("Lua error"))
        val fixed = page("Fixed", errorsRemoved = listOf("Lua error"))

        val report = renderReport(listOf(broken, fixed), compared = 2, ReportFormat.MARKDOWN)

        report shouldContain "## New errors"
        report shouldContain "### Broken"
        report shouldContain "### Fixed"
        report shouldContain "- Errors removed: Lua error"
    }

    @Test
    fun `a page that only lost a category is counted as changing its categories`() {
        val moved = page("Moved", categoriesRemoved = listOf("Rocks"))

        renderSummary(listOf(moved), compared = 1) shouldContain "1 change categories"
        renderReport(listOf(moved), compared = 1, ReportFormat.WIKITEXT) shouldContain
            "* Categories removed: <nowiki>Rocks</nowiki>"
    }

    @Test
    fun `a Lua time known only one way is shown with a question mark for the other`() {
        val pages = listOf(page("Before", diff = "-a", before = 5), page("After", diff = "-a", after = 7))

        val report = renderReport(pages, compared = 2, ReportFormat.HTML)

        report shouldContain "<p>Lua time: 5ms → ?</p>"
        report shouldContain "<p>Lua time: ? → 7ms</p>"
    }
}

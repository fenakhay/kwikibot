package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.ScriptedPrompt
import com.fenakhay.kwikibot.bot.run.BotReport
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.StopReason
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

/** What `act` does with the changes to pages that are not edits: listing them, making them, and stopping. */
class ActTest {

    private val pages = FakePageService("A" to "a", "B" to "b", "C" to "c", "Stop" to "false")
    private val wiki = FakeWiki(pages)
    private val config =
        BotConfig.parse("[bot]\nname = \"TestBot\"\ncontact = \"https://example.org/TestBot\"\n")
    private val lines = mutableListOf<String>()

    private fun start(options: CommonOptions) = BotStart(wiki, options, emptyList(), config)

    private val all = flowOf(pages.ref("A"), pages.ref("B"), pages.ref("C"))

    private fun deleting(page: PageRef): PageAction? {
        val title = page.title.text
        if (title == "B") return null
        return PageAction("delete $title") { pages.delete(page) }
    }

    @Test
    fun `a dry run lists what it would do and changes nothing`() = runTest {
        val status = start(CommonOptions()).act(all, null, lines::add) { page -> deleting(page) }

        status shouldBe 0
        lines shouldBe
            listOf(
                "would delete A",
                "B: skipped, nothing to do",
                "would delete C",
                "processed=3 saved=0 pending=2 skipped=1 refused=0 failed=0",
            )
        pages.text("A") shouldBe "a"
    }

    @Test
    fun `a run that saves makes each action and leaves what the plan skips`() = runTest {
        val status =
            start(CommonOptions(save = true)).act(all, null, lines::add) { page ->
                if (page.title.text == "C") skip("kept on purpose")
                deleting(page)
            }

        status shouldBe 0
        lines shouldBe
            listOf(
                "delete A",
                "B: skipped, nothing to do",
                "C: skipped, kept on purpose",
                "processed=3 saved=1 pending=0 skipped=2 refused=0 failed=0",
            )
        pages.text("A") shouldBe null
        pages.text("C") shouldBe "c"
    }

    @Test
    fun `the limit caps the pages taken from the source`() = runTest {
        start(CommonOptions(save = true, limit = 1)).act(all, null, lines::add) { page -> deleting(page) }

        lines.last() shouldBe "processed=1 saved=1 pending=0 skipped=0 refused=0 failed=0"
        pages.text("C") shouldBe "c"
    }

    @Test
    fun `a stop page that says stop before the run lets nothing happen`() = runTest {
        val stopped = FakeWiki(FakePageService("A" to "a", "Stop" to "please stop"))
        val start = BotStart(stopped, CommonOptions(save = true, stopPage = "Stop"), emptyList(), config)

        val status = start.act(flowOf(stopped.ref("A")), null, lines::add) { error("never asked") }

        status shouldBe 1
        lines shouldBe
            listOf(
                "processed=0 saved=0 pending=0 skipped=0 refused=0 failed=0 " +
                    "(stopped early: policy, 0 not attempted)"
            )
    }

    @Test
    fun `a stop page deleted during the run stops it before the next action`() = runTest {
        val status =
            start(CommonOptions(save = true, stopPage = "Stop")).act(all, null, lines::add) { page ->
                PageAction("delete ${page.title.text}") {
                    pages.delete(page)
                    pages.delete(pages.ref("Stop"))
                }
            }

        status shouldBe 1
        lines.first() shouldBe "delete A"
        lines.last() shouldBe
            "processed=1 saved=1 pending=0 skipped=0 refused=0 failed=0 (stopped early: policy, 1 not attempted)"
        pages.text("B") shouldBe "b"
    }

    @Test
    fun `a stop page that cannot be read stops the run`() = runTest {
        val failing =
            Actions(start(CommonOptions(save = true)), StopPolicy { error("unreachable") }, null, lines::add)

        val report = failing.run(all) { error("never asked") }

        report.stopReason shouldBe StopReason.POLICY_UNREACHABLE
        pages.text("A") shouldBe "a"
    }

    @Test
    fun `a failure fails its page alone unless the wiki refuses the account`() = runTest {
        val status =
            start(CommonOptions(save = true)).act(all, null, lines::add) { page ->
                when (page.title.text) {
                    "A" -> PageAction("delete A") { throw WikiError.Api("cantdelete", "no\u001b") }
                    "B" -> throw IllegalArgumentException("bad title")
                    else -> PageAction("delete C") { throw WikiError.Auth.NotLoggedIn("delete") }
                }
            }

        status shouldBe 1
        lines shouldBe
            listOf(
                "A: failed, API error [cantdelete]: no\\u001B",
                "B: failed, bad title",
                "C: failed, not logged in, which delete requires",
                "processed=3 saved=0 pending=0 skipped=0 refused=0 failed=3 " +
                    "(stopped early: auth, 0 not attempted)",
            )
    }

    @Test
    fun `a read-only wiki a refused request and a misconfiguration each stop the run`() = runTest {
        val errors =
            mapOf(
                WikiError.ReadOnly("maintenance") to StopReason.READ_ONLY,
                WikiError.Configuration.MissingExtension("Cite") to StopReason.CONFIGURATION,
                WikiError.Transport.Refused(403, "https://test.example.org/w/api.php", "") to
                    StopReason.REFUSED,
            )
        for (entry in errors) {
            val actions = Actions(start(CommonOptions(save = true)), StopPolicy.NONE, null, lines::add)
            val report =
                actions.run(all) { page -> PageAction("delete ${page.title.text}") { throw entry.key } }

            report.stopReason shouldBe entry.value
            report.failed shouldBe 1
        }
        val actions = Actions(start(CommonOptions(save = true)), StopPolicy.NONE, null, lines::add)
        actions.run(all) { error("cannot plan") }.failed shouldBe 3
    }

    @Test
    fun `a run keeps no more problems than a report holds and counts them all`() = runTest {
        val many = (1..BotReport.PROBLEM_LIMIT + 1).map { pages.ref("Page $it") }.asFlow()

        val report =
            Actions(start(CommonOptions()), StopPolicy.NONE, null, lines::add).run(many) { error("no") }

        report.failed shouldBe BotReport.PROBLEM_LIMIT + 1
        report.problems.size shouldBe BotReport.PROBLEM_LIMIT
    }

    @Test
    fun `a run that asks about each action reads the terminal only when there is one to ask about`() =
        runTest {
            start(CommonOptions(save = true, ask = true)).act(emptyList<PageRef>().asFlow()) { null } shouldBe
                0
        }

    @Test
    fun `asked about each action a person can skip it, do the rest, or quit`() = runTest {
        start(CommonOptions(save = true)).act(all, ScriptedPrompt(listOf("n", "a")), lines::add) { page ->
            PageAction("delete ${page.title.text}") {
                pages.delete(page)
            }
        }

        lines.take(3) shouldBe listOf("A: skipped, declined on review", "delete B", "delete C")
        pages.text("A") shouldBe "a"
        lines.clear()

        val status =
            start(CommonOptions(save = true)).act(all, ScriptedPrompt(listOf("q")), lines::add) { page ->
                PageAction("delete ${page.title.text}") { error("never done") }
            }

        status shouldBe 1
        lines.single() shouldBe
            "processed=0 saved=0 pending=0 skipped=0 refused=0 failed=0 (stopped early: policy, 1 not attempted)"
        pages.text("A") shouldBe "a"
    }

    @Test
    fun `the public forms take a page source or a flow and print to standard output`() = runTest {
        val start = start(CommonOptions())

        start.act(PageSource.titles(listOf("A"))) { page ->
            PageAction("delete ${page.title.text}") {}
        } shouldBe 0
        start.act(flowOf(pages.ref("A"))) { null } shouldBe 0
        pages.text("A") shouldBe "a"
    }
}

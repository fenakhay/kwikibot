package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.ScriptedPrompt
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

/** Runs of actions that are not edits, held to the same stops and caps as edits. */
class ActionRunTest {

    private val pages = FakePageService("a" to "x", "b" to "x", "c" to "x", "d" to "x")
    private val wiki = FakeWiki(pages)
    private val all = listOf("a", "b", "c", "d").map { pages.ref(it) }

    private fun refs(vararg titles: String) = titles.map { pages.ref(it) }.asFlow()

    /** A policy that lets [allowed] checks through and then says stop. */
    private class Counting(private val allowed: Int) : StopPolicy {
        var asked = 0

        override suspend fun mayContinue(): Boolean = ++asked <= allowed
    }

    @Test
    fun `a dry run plans every action and does none`() = runTest {
        val done = mutableListOf<PageRef>()
        val outcomes = mutableListOf<ActionOutcome>()

        val report =
            actionRun(StopPolicy { false }) {
                source(all.asFlow())
                act { page -> PlannedAction("purge ${page.title}") { done += page } }
                onOutcome = { outcomes += it }
            }

        report.pending shouldBe 4
        report.done shouldBe 0
        done shouldBe emptyList()
        outcomes.first() shouldBe ActionOutcome.Pending(all.first(), "purge a")
    }

    @Test
    fun `a run that acts does each action and skips the pages with nothing to do`() = runTest {
        val done = mutableListOf<PageRef>()

        val report =
            wiki.actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { page ->
                    when (page.title.text) {
                        "b" -> null
                        "c" -> skip("protected")
                        else -> PlannedAction("purge") { done += page }
                    }
                }
                dryRun = false
            }

        report.done shouldBe 2
        report.skipped shouldBe 2
        report.clean shouldBe true
        done shouldBe listOf(pages.ref("a"), pages.ref("d"))
    }

    @Test
    fun `the stop policy is asked before the run and before each action`() = runTest {
        val refused =
            actionRun(StopPolicy { false }) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                dryRun = false
            }
        refused shouldBe ActionReport(stopped = true, stopReason = StopReason.POLICY)

        val policy = Counting(allowed = 1 + 2)
        val report =
            actionRun(policy) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                dryRun = false
            }

        report.done shouldBe 2
        report.notAttempted shouldBe 1
        report.stopReason shouldBe StopReason.POLICY
    }

    @Test
    fun `a stop policy that cannot be read stops the run`() = runTest {
        val report =
            actionRun(StopPolicy { error("the wiki is down") }) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                dryRun = false
            }

        report.stopReason shouldBe StopReason.POLICY_UNREACHABLE
    }

    @Test
    fun `the cap on actions stops the run with the rest not attempted`() = runTest {
        val report =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                maxActions = 2
                dryRun = false
            }

        report.done shouldBe 2
        report.notAttempted shouldBe 1
        report.stopReason shouldBe StopReason.POLICY
    }

    @Test
    fun `an error about one page fails it alone and one about the account stops the run`() = runTest {
        val report =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { page ->
                    PlannedAction("delete") {
                        when (page.title.text) {
                            "a" -> throw WikiError.Api("cantdelete", "No.")
                            "b" -> throw WikiError.Auth.MissingRight("delete")
                        }
                    }
                }
                dryRun = false
            }

        report.failed shouldBe 2
        report.problems.map { it.ref } shouldBe listOf(pages.ref("a"), pages.ref("b"))
        report.stopReason shouldBe StopReason.AUTH
        report.processed shouldBe 2
    }

    @Test
    fun `a review can skip an action or stop the run`() = runTest {
        val report =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                review = AskEachAction(ScriptedPrompt(listOf("y", "n", "q")))::review
                dryRun = false
            }

        report.done shouldBe 1
        report.skipped shouldBe 1
        report.notAttempted shouldBe 1
        report.stopReason shouldBe StopReason.POLICY
    }

    @Test
    fun `a resumed run leaves out the pages it finished and retrying works through what failed`() = runTest {
        val directory = temporaryDirectory("kwikibot-actions")
        val first =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { page -> PlannedAction("x") { check(page.title.text != "c") { "busy" } } }
                state = RunState(directory)
                dryRun = false
            }
        first.failed shouldBe 1

        val seen = mutableListOf<String>()
        val resumed =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { page -> PlannedAction("x") { seen += page.title.text } }
                state = RunState(directory)
                resume = true
                dryRun = false
            }
        resumed.resumed shouldBe 3
        seen shouldBe listOf("c")

        val retried =
            actionRun(StopPolicy.NONE) {
                act { PlannedAction("x") {} }
                state = RunState(directory)
                retryFailures = true
                dryRun = false
            }
        retried.processed shouldBe 0
    }

    @Test
    fun `retrying under a new state version leaves the failures of the old one aside as an edit run does`() =
        runTest {
            val directory = temporaryDirectory("kwikibot-actions")
            val first =
                RunState(directory).use { old ->
                    actionRun(StopPolicy.NONE) {
                        source(all.asFlow())
                        act { page -> PlannedAction("x") { check(page.title.text != "c") { "busy" } } }
                        state = old
                        stateVersion = "1"
                        dryRun = false
                    }
                }
            first.failed shouldBe 1

            val seen = mutableListOf<String>()
            val retried =
                RunState(directory).use { new ->
                    actionRun(StopPolicy.NONE) {
                        act { page -> PlannedAction("x") { seen += page.title.text } }
                        state = new
                        stateVersion = "2"
                        retryFailures = true
                        dryRun = false
                    }
                }

            retried.processed shouldBe 0
            seen shouldBe emptyList()
        }

    @Test
    fun `the common flags set an action run up`() = runTest {
        val [options, _] = CommonOptions.parse(listOf("--save", "--limit", "2", "--no-progress"))
        val done = mutableListOf<PageRef>()

        val report =
            wiki.actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { page -> PlannedAction("x") { done += page } }
                options.applyTo(this, wiki)
            }

        report.done shouldBe 2
        done.size shouldBe 2
    }

    @Test
    fun `several pages at once are acted on counted and shown`() = runTest {
        val progress = Progress(total = null)
        val report =
            wiki.actionRun(StopPolicy.NONE) {
                source(PageSource.titles(listOf("a", "b", "c", "d")), wiki)
                act { page ->
                    when (page.title.text) {
                        "A" -> null
                        "B" -> PlannedAction("fail") { error("no") }
                        else -> PlannedAction("purge") {}
                    }
                }
                concurrency = 2
                maxActions = 2
                this.progress = progress
                expectedPages = 4
                dryRun = false
            }

        report.done shouldBe 1
        report.skipped shouldBe 1
        report.failed shouldBe 1
        report.stopped shouldBe true
        report.toString() shouldBe
            "processed=3 done=1 pending=0 skipped=1 failed=1 (stopped early: policy, 1 not attempted)"
        report.clean shouldBe false
        report.problemsTruncated shouldBe false
        progress.snapshot().processed shouldBe 3
        ActionReport(done = 2, resumed = 1).toString() shouldBe
            "processed=0 done=2 pending=0 skipped=0 failed=0 resumed=1"
        PlannedAction("purge a") {}.toString() shouldBe "purge a"
    }

    @Test
    fun `asked about each action a person can do the rest without being asked again`() = runTest {
        val dry =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                progress = Progress(total = 4)
            }
        dry.pending shouldBe 4

        val report =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                review = AskEachAction(ScriptedPrompt(listOf("a")))::review
                dryRun = false
            }

        report.done shouldBe 4
    }

    @Test
    fun `the limit the finish and the cap on problems are kept`() = runTest {
        var finished: ActionReport? = null
        val many = (1..BotReport.PROBLEM_LIMIT + 2).map { pages.ref("p$it") }.asFlow()

        val limited =
            actionRun(StopPolicy.NONE) {
                source(all.asFlow())
                act { PlannedAction("x") {} }
                limit = 2
                onFinished = { finished = it }
            }
        val failing =
            actionRun(StopPolicy.NONE) {
                source(many)
                act { error("no") }
                progress = Progress(total = null).also { it.maxEdits = 3 }
            }

        limited.pending shouldBe 2
        finished shouldBe limited
        failing.failed shouldBe BotReport.PROBLEM_LIMIT + 2
        failing.problems.size shouldBe BotReport.PROBLEM_LIMIT
        failing.problemsTruncated shouldBe true
    }

    @Test
    fun `the common flags ask before each action record the state and join the stops`() = runTest {
        val directory = temporaryDirectory("kwikibot-action-flags")
        val stopped = FakeWiki(FakePageService("a" to "x", "User:Bot/Stop" to "stop"))
        val [options, _] =
            CommonOptions.parse(
                listOf(
                    "--save",
                    "--ask",
                    "--no-progress",
                    "--stop-page",
                    "User:Bot/Stop",
                    "--state",
                    "$directory",
                )
            )
        val builder = ActionRunBuilder().apply { stopPolicy = StopPolicy.NONE }

        options.applyTo(builder, stopped)

        builder.dryRun shouldBe false
        (builder.review != null) shouldBe true
        builder.progress shouldBe null
        (builder.state != null) shouldBe true
        builder.stopPolicy.mayContinue() shouldBe false
        val fresh = ActionRunBuilder()
        CommonOptions().applyTo(fresh, stopped)
        (fresh.progress != null) shouldBe true
        fresh.stopPolicy shouldBe StopPolicy.NONE
    }

    @Test
    fun `a run without an action or a source is refused`() = runTest {
        assertFailsWith<IllegalArgumentException> { actionRun(StopPolicy.NONE) { source(refs("a")) } }
        assertFailsWith<IllegalArgumentException> { actionRun(StopPolicy.NONE) { act { null } } }
        assertFailsWith<IllegalArgumentException> {
            actionRun(StopPolicy.NONE) {
                source(refs("a"))
                act { null }
                concurrency = 0
            }
        }
        assertFailsWith<IllegalArgumentException> {
            actionRun(StopPolicy.NONE) {
                act { null }
                retryFailures = true
            }
        }
        assertFailsWith<IllegalArgumentException> {
            actionRun(StopPolicy.NONE) {
                source(refs("a"))
                act { null }
                stateVersion = "2"
            }
        }
        report(ActionOutcome.Failed(pages.ref("a"), IllegalStateException("x")))
    }

    private fun report(outcome: ActionOutcome) = outcome.shouldBeInstanceOf<ActionOutcome.Failed>()
}

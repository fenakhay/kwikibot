package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import kotlin.test.Test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

/** Action runs stopped while pages are on their way, and actions refused for what they were given. */
class ActionRunCornersTest {

    private val pages = FakePageService("a" to "x", "b" to "x", "c" to "x")

    private fun refs(vararg titles: String) = titles.map { pages.ref(it) }.asFlow()

    @Test
    fun `a page taken before a review stopped the run and started after is not attempted`() = runTest {
        val report =
            actionRun(StopPolicy.NONE) {
                source(refs("a", "b"))
                act { page -> PlannedAction("purge ${page.title}") {} }
                review = { _, _ -> ActionDecision.STOP }
                concurrency = 2
                dryRun = false
            }

        report.notAttempted shouldBe 2
        report.done shouldBe 0
        report.stopReason shouldBe StopReason.POLICY
    }

    @Test
    fun `an action that waited for its review while the run was stopped is not attempted`() = runTest {
        val bPlanned = CompletableDeferred<Unit>()
        val aStopped = CompletableDeferred<Unit>()
        val done = mutableListOf<String>()

        val report =
            actionRun(StopPolicy.NONE) {
                source(refs("a", "b"))
                act { page ->
                    if (page == pages.ref("b")) {
                        bPlanned.complete(Unit)
                        aStopped.await()
                    }
                    PlannedAction("purge ${page.title}") { done += page.title.text }
                }
                review = { page, _ ->
                    if (page == pages.ref("a")) {
                        bPlanned.await()
                        aStopped.complete(Unit)
                        ActionDecision.STOP
                    } else {
                        ActionDecision.PERFORM
                    }
                }
                concurrency = 2
                dryRun = false
            }

        done shouldBe emptyList()
        report.notAttempted shouldBe 2
    }

    @Test
    fun `an action refused for what it was given fails its page and the run goes on`() = runTest {
        val report =
            actionRun(StopPolicy.NONE) {
                source(refs("a", "b"))
                act { page ->
                    PlannedAction("move ${page.title}") {
                        require(page != pages.ref("a")) { "cannot move a page onto itself" }
                    }
                }
                dryRun = false
            }

        report.failed shouldBe 1
        report.done shouldBe 1
        report.problems.single().error.message.orEmpty() shouldContain "onto itself"
    }

    @Test
    fun `a report of a run marked stopped with no reason says it stopped and gives no reason`() {
        ActionReport(stopped = true).toString() shouldEndWith " (stopped early, 0 not attempted)"
        BotReport(stopped = true).toString() shouldEndWith " (stopped early, 0 not attempted)"
        ActionReport(stopped = true, stopReason = StopReason.READ_ONLY).toString() shouldEndWith
            " (stopped early: read-only, 0 not attempted)"
        BotReport(stopped = true, stopReason = StopReason.READ_ONLY).toString() shouldEndWith
            " (stopped early: read_only, 0 not attempted)"
    }
}

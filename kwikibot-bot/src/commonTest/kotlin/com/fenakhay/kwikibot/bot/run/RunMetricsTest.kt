package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.net.metrics.Metrics
import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

class RunMetricsTest {

    private val pages = FakePageService("a" to "old", "b" to "old", "c" to "same")

    @Test
    fun `a run counts each page by its outcome and each edit it saved`() = runTest {
        val metrics = Metrics()
        val reports = mutableListOf<BotReport>()

        val report =
            botRun(pages, StopPolicy.NONE, null) {
                source(listOf("a", "b", "c", "gone").map { pages.ref(it) }.asFlow())
                transform { page ->
                    when (page.ref) {
                        pages.ref("a") -> Edit("new", "s")
                        pages.ref("c") -> Edit("same", "s")
                        else -> null
                    }
                }
                dryRun = false
                onOutcome = metrics.outcomes()
                onFinished = {
                    reports += it
                    metrics.finished()(it)
                }
            }

        reports shouldBe listOf(report)
        report.saved shouldBe 1
        val snapshot = metrics.snapshot()
        snapshot.value("kwikibot_pages_total", "outcome" to "saved") shouldBe 1.0
        snapshot.value("kwikibot_pages_total", "outcome" to "skipped") shouldBe 1.0
        snapshot.value("kwikibot_pages_total", "outcome" to "unchanged") shouldBe 1.0
        snapshot.value("kwikibot_pages_total", "outcome" to "missing") shouldBe 1.0
        snapshot.value("kwikibot_edits_total") shouldBe 1.0
        snapshot.total("kwikibot_run_stops_total") shouldBe 0.0
    }

    @Test
    fun `a run the stop policy halts counts its stop once however many pages it left`() = runTest {
        val metrics = Metrics()
        var checks = 0

        val report =
            botRun(pages, StopPolicy { checks++ == 0 }, null) {
                source(listOf("a", "b").map { pages.ref(it) }.asFlow())
                transform { Edit("new", "s") }
                dryRun = false
                readBatch = 2
                onOutcome = metrics.outcomes()
                onFinished = metrics.finished()
            }

        report.notAttempted shouldBe 2
        val snapshot = metrics.snapshot()
        snapshot.value("kwikibot_pages_total", "outcome" to "not-attempted") shouldBe 2.0
        snapshot.value("kwikibot_run_stops_total", "reason" to "policy") shouldBe 1.0
        snapshot.total("kwikibot_run_stops_total") shouldBe 1.0
    }

    @Test
    fun `a run stopped before it read anything still counts its stop`() = runTest {
        val metrics = Metrics()

        val report =
            botRun(pages, StopPolicy { false }, null) {
                source(listOf("a").map { pages.ref(it) }.asFlow())
                transform { Edit("new", "s") }
                dryRun = false
                onOutcome = metrics.outcomes()
                onFinished = metrics.finished()
            }

        report.processed shouldBe 0
        metrics.snapshot().total("kwikibot_pages_total") shouldBe 0.0
        metrics.snapshot().value("kwikibot_run_stops_total", "reason" to "policy") shouldBe 1.0
    }

    @Test
    fun `every outcome is counted under its own label`() {
        val metrics = Metrics()
        val count = metrics.outcomes()
        val ref = pages.ref("a")

        count(PageOutcome.Failed(ref, WikiError.Api("x", "y")))
        count(PageOutcome.Pending(ref, Edit("new", "s"), "old"))
        count(PageOutcome.Refused(ref, EditOutcome.Conflict(ref, "conflict")))
        count(PageOutcome.Saved(ref, RevisionId(2)))
        count(PageOutcome.NotAttempted(ref, StopReason.POLICY_UNREACHABLE))

        val snapshot = metrics.snapshot()
        snapshot.value("kwikibot_pages_total", "outcome" to "failed") shouldBe 1.0
        snapshot.value("kwikibot_pages_total", "outcome" to "pending") shouldBe 1.0
        snapshot.value("kwikibot_pages_total", "outcome" to "refused") shouldBe 1.0
        snapshot.value("kwikibot_pages_total", "outcome" to "not-attempted") shouldBe 1.0
        snapshot.value("kwikibot_edits_total") shouldBe 1.0
        snapshot.total("kwikibot_run_stops_total") shouldBe 0.0
    }

    @Test
    fun `a stop reason is spelled with hyphens`() {
        val metrics = Metrics()

        metrics.finished()(BotReport(stopped = true, stopReason = StopReason.READ_ONLY))
        metrics.finished()(BotReport())

        metrics.snapshot().value("kwikibot_run_stops_total", "reason" to "read-only") shouldBe 1.0
        metrics.snapshot().total("kwikibot_run_stops_total") shouldBe 1.0
    }
}

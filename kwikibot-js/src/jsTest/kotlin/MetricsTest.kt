import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.js.Promise
import kotlin.test.Test
import kotlinx.coroutines.await
import kotlinx.coroutines.test.runTest

class MetricsTest {

    private val contact = "https://example.org/TestBot"

    private val login = BotPassword("TestBot", "task", "secret")

    /** Lets the event loop run until [condition] holds, since a fleet's events are read on it. */
    private suspend fun settled(condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            Promise<Unit> { resolve, _ -> js("setTimeout")({ resolve(Unit) }, 1) }.await()
        }
        error("it never happened")
    }

    private fun both(
        first: (report: BotReport) -> Unit,
        second: (report: BotReport) -> Unit,
    ): (report: BotReport) -> Unit = { report ->
        first(report)
        second(report)
    }

    @Test
    fun `a client's requests are counted through the listener and written as Prometheus text`() = runTest {
        val metrics = createMetrics()
        val mock = MockWiki()
        var heard = 0
        val wiki =
            connectWith(
                    "test.example.org",
                    contact,
                    optionsOf(
                        "throttle" to optionsOf<ThrottleOptions>("read" to 0.0, "write" to 0.0),
                        "listener" to
                            joinListeners(
                                arrayOf(
                                    metrics.listener,
                                    optionsOf<ListenerOptions>(
                                        "onResponse" to { _: Record<String, String>, _: Any? -> heard++ }
                                    ),
                                )
                            ),
                    ),
                    mock.engine,
                )
                .await()

        wiki.categoryMembers("Lava").take()

        val snapshot = metrics.snapshot()
        val sent = mock.requests.size.toDouble()
        val reads =
            snapshot.value("kwikibot_requests_total", optionsOf("action" to "query", "kind" to "read"))
        (reads > 0.0) shouldBe true
        heard.toDouble() shouldBe sent
        snapshot.value("kwikibot_requests_total") shouldBe 0.0
        snapshot.total("kwikibot_requests_total") shouldBe sent
        val took = snapshot.samples.single { it.name == "kwikibot_request_seconds" }
        took.kind shouldBe "histogram"
        took.count shouldBe sent
        took.buckets!!.last().upperBound shouldBe Double.POSITIVE_INFINITY
        took.buckets!!.last().count shouldBe sent
        val counted =
            snapshot.samples.single {
                it.name == "kwikibot_requests_total" && it.labels.toMap()["action"] == "query"
            }
        counted.kind shouldBe "counter"
        counted.labels.toMap() shouldBe mapOf("action" to "query", "kind" to "read")
        counted.value shouldBe reads
        counted.count shouldBe null
        counted.buckets shouldBe null
        metrics.prometheusText() shouldContain "kwikibot_requests_total{action=\"query\",kind=\"read\"} "
        wiki.close()
    }

    @Test
    fun `a run's pages are counted by outcome`() = runTest {
        val metrics = createMetrics()
        val wiki = MockWiki(mapOf("Volcano" to "ash\n", "Etna" to "lava\n")).open(login)
        val options: dynamic = js("({})")
        options.source = pageSourceOfTitles(arrayOf("Volcano", "Etna", "Nope"))
        options.transform = { page: Page ->
            if ("ash" in page.text) optionsOf<PageEdit>("text" to "tephra\n", "summary" to "s") else null
        }
        options.onOutcome = metrics.outcomes()
        options.onFinished = metrics.finished()
        val reports = mutableListOf<BotReport>()
        val stopped: dynamic = js("({})")
        stopped.source = pageSourceOfTitles(arrayOf("Volcano"))
        stopped.transform = options.transform
        stopped.dryRun = false
        stopped.stopPolicy = stopPolicyOf { answering(false) }
        stopped.onOutcome = metrics.outcomes()
        stopped.onFinished = both(metrics.finished()) { report: BotReport -> reports += report }

        wiki.botRun(options.unsafeCast<BotRunOptions>()).await()
        val report = wiki.botRun(stopped.unsafeCast<BotRunOptions>()).await()

        reports.single().stopReason shouldBe report.stopReason
        val snapshot = metrics.snapshot()
        snapshot.value("kwikibot_run_stops_total", optionsOf("reason" to "policy")) shouldBe 1.0
        snapshot.total("kwikibot_run_stops_total") shouldBe 1.0
        snapshot.value("kwikibot_pages_total", optionsOf("outcome" to "pending")) shouldBe 1.0
        snapshot.value("kwikibot_pages_total", optionsOf("outcome" to "skipped")) shouldBe 1.0
        snapshot.value("kwikibot_pages_total", optionsOf("outcome" to "missing")) shouldBe 1.0
        wiki.close()
    }

    @Test
    fun `a fleet's runs are counted by bot and status`() = runTest {
        val metrics = createMetrics()
        val options: dynamic = js("({})")
        options.server = "test.example.org"
        options.contact = "https://example.org/me"
        options.login = login
        val spec: dynamic = js("({})")
        spec.id = "good"
        spec.description = "does things"
        spec.run = { _: RunContext -> null }
        val fleet =
            createFleet(
                    options.unsafeCast<FleetOptions>(),
                    arrayOf(spec.unsafeCast<BotSpec>()),
                    MockWiki().engine,
                )
                .await()

        metrics.observe(fleet)
        fleet.start("good")
        fleet.idle().await()
        settled { metrics.snapshot().total("kwikibot_runs_total") == 1.0 }

        val snapshot = metrics.snapshot()
        snapshot.value("kwikibot_runs_total", optionsOf("bot" to "good", "status" to "done")) shouldBe 1.0
        val running = snapshot.samples.single { it.name == "kwikibot_runs_running" }
        running.kind shouldBe "gauge"
        running.value shouldBe 0.0
        fleet.close()
    }
}

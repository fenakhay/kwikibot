package com.fenakhay.kwikibot.net.metrics

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

class MetricsTest {

    @Test
    fun `the Prometheus text has each name typed and each series on a line of its own`() {
        val metrics = Metrics(listOf(0.5, 0.125))

        metrics.count("kwikibot_requests_total", "kind" to "read", "action" to "query")
        metrics.count("kwikibot_requests_total", "action" to "query", "kind" to "read", by = 2.0)
        metrics.count("kwikibot_requests_total", "action" to "edit", "kind" to "write")
        metrics.count("odd_total", "say" to "a \"quoted\" \\path\nline")
        metrics.gauge("kwikibot_runs_running", "bot" to "a", value = 2.0)
        metrics.adjust("kwikibot_runs_running", "bot" to "a", by = -0.75)
        metrics.observe("kwikibot_request_seconds", value = 0.0625)
        metrics.observe("kwikibot_request_seconds", value = 0.25)
        metrics.observe("kwikibot_request_seconds", value = 7.0)

        metrics.prometheusText() shouldBe
            """
            # HELP kwikibot_request_seconds How long requests took, from being asked for to being done with.
            # TYPE kwikibot_request_seconds histogram
            kwikibot_request_seconds_bucket{le="0.125"} 1
            kwikibot_request_seconds_bucket{le="0.5"} 2
            kwikibot_request_seconds_bucket{le="+Inf"} 3
            kwikibot_request_seconds_sum 7.3125
            kwikibot_request_seconds_count 3
            # HELP kwikibot_requests_total Requests a wiki answered or failed, by API action and kind.
            # TYPE kwikibot_requests_total counter
            kwikibot_requests_total{action="edit",kind="write"} 1
            kwikibot_requests_total{action="query",kind="read"} 3
            # HELP kwikibot_runs_running Fleet runs being worked on or waiting for an answer, by bot.
            # TYPE kwikibot_runs_running gauge
            kwikibot_runs_running{bot="a"} 1.25
            # TYPE odd_total counter
            odd_total{say="a \"quoted\" \\path\nline"} 1

            """
                .trimIndent()
    }

    @Test
    fun `a histogram with labels puts the bound last and an empty registry writes nothing`() {
        Metrics().prometheusText() shouldBe ""

        val metrics = Metrics(listOf(1.0))
        metrics.observe("took_seconds", "kind" to "read", value = 2.0)

        metrics.prometheusText() shouldBe
            """
            # TYPE took_seconds histogram
            took_seconds_bucket{kind="read",le="1"} 0
            took_seconds_bucket{kind="read",le="+Inf"} 1
            took_seconds_sum{kind="read"} 2
            took_seconds_count{kind="read"} 1

            """
                .trimIndent()
    }

    @Test
    fun `numbers that are not whole or not finite are written as Prometheus reads them`() {
        val metrics = Metrics()
        metrics.gauge("a", value = Double.NaN)
        metrics.gauge("b", value = Double.POSITIVE_INFINITY)
        metrics.gauge("c", value = Double.NEGATIVE_INFINITY)
        metrics.gauge("d", value = 1e16)
        metrics.gauge("e", value = -3.0)

        val values = metrics.prometheusText().lines().filter { it.isNotEmpty() && !it.startsWith("#") }

        values.take(3) shouldBe listOf("a NaN", "b +Inf", "c -Inf")
        values[3].substringAfter(' ').toDouble() shouldBe 1e16
        values[4] shouldBe "e -3"
    }

    @Test
    fun `counts made at once from many threads all count`() = runTest {
        val metrics = Metrics(listOf(1.0))

        withContext(Dispatchers.Default) {
            coroutineScope {
                repeat(THREADS) { thread ->
                    launch {
                        repeat(EACH) {
                            metrics.count("hits_total", "thread" to "${thread % 2}")
                            metrics.count("all_total", by = 0.5)
                            metrics.adjust("level", by = 1.0)
                            metrics.observe("took_seconds", value = 2.0)
                        }
                    }
                }
            }
        }

        val snapshot = metrics.snapshot()
        snapshot.value("hits_total", "thread" to "0") shouldBe (THREADS / 2 * EACH).toDouble()
        snapshot.total("hits_total") shouldBe (THREADS * EACH).toDouble()
        snapshot.value("all_total") shouldBe THREADS * EACH * 0.5
        snapshot.value("level") shouldBe (THREADS * EACH).toDouble()
        val took = snapshot.histogram("took_seconds")!!
        took.count shouldBe (THREADS * EACH).toLong()
        took.sum shouldBe THREADS * EACH * 2.0
        took.buckets shouldBe
            listOf(
                MetricSample.Histogram.Bucket(1.0, 0),
                MetricSample.Histogram.Bucket(Double.POSITIVE_INFINITY, (THREADS * EACH).toLong()),
            )
    }

    @Test
    fun `a snapshot reads each kind of series and says nothing of what was never recorded`() {
        val metrics = Metrics()
        metrics.count("a_total", "x" to "1", by = 2.0)
        metrics.gauge("g", "x" to "1", value = 5.0)
        metrics.observe("h_seconds", value = 0.001)

        val snapshot = metrics.snapshot()

        snapshot.samples shouldBe
            listOf(
                MetricSample.Counter("a_total", mapOf("x" to "1"), 2.0),
                MetricSample.Gauge("g", mapOf("x" to "1"), 5.0),
                snapshot.histogram("h_seconds")!!,
            )
        snapshot.value("g", "x" to "1") shouldBe 5.0
        snapshot.total("g") shouldBe 5.0
        snapshot.total("h_seconds") shouldBe 0.0
        snapshot.value("h_seconds") shouldBe 0.0
        snapshot.value("a_total") shouldBe 0.0
        snapshot.value("none") shouldBe 0.0
        snapshot.histogram("a_total").shouldBeNull()
        snapshot.histogram("h_seconds")!!.buckets.first() shouldBe MetricSample.Histogram.Bucket(0.005, 1)
        snapshot.histogram("h_seconds")!!.labels shouldBe emptyMap()
    }

    @Test
    fun `what cannot be a series is refused`() {
        val metrics = Metrics()
        metrics.count("a_total")

        assertFailsWith<IllegalArgumentException> { metrics.count("a_total", by = -1.0) }
        assertFailsWith<IllegalArgumentException> { metrics.gauge("a_total", value = 1.0) }
        assertFailsWith<IllegalArgumentException> { metrics.observe("a_total", "x" to "y", value = 1.0) }
        assertFailsWith<IllegalArgumentException> { metrics.count("1st") }
        assertFailsWith<IllegalArgumentException> { metrics.count("b_total", "bad-label" to "x") }
        assertFailsWith<IllegalArgumentException> { metrics.count("b_total", "__reserved" to "x") }
        assertFailsWith<IllegalArgumentException> { metrics.count("b_total", "x" to "1", "x" to "2") }
        assertFailsWith<IllegalArgumentException> { metrics.observe("c_seconds", "le" to "1", value = 1.0) }
        assertFailsWith<IllegalArgumentException> { Metrics(listOf(Double.POSITIVE_INFINITY)) }
        metrics.snapshot().samples.map { it.name } shouldBe listOf("a_total")
    }

    @Test
    fun `a registry given no bounds counts into buckets from five milliseconds to ten seconds`() {
        val metrics = Metrics()
        metrics.observe("took_seconds", value = 20.0)

        Metrics.DEFAULT_BUCKETS.first() shouldBe 0.005
        Metrics.DEFAULT_BUCKETS.last() shouldBe 10.0
        metrics.snapshot().histogram("took_seconds")!!.buckets.map { it.upperBound } shouldBe
            Metrics.DEFAULT_BUCKETS + Double.POSITIVE_INFINITY
    }

    @Test
    fun `a name used as another kind of series is refused with both kinds named`() {
        val metrics = Metrics()
        metrics.count("a_total")

        assertFailsWith<IllegalArgumentException> { metrics.gauge("a_total", "x" to "y", value = 1.0) }
            .message shouldBe "a_total is a counter, so it cannot be used as a gauge"
    }

    private companion object {
        const val THREADS = 8
        const val EACH = 500
    }
}

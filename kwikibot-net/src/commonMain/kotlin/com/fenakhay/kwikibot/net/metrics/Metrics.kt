package com.fenakhay.kwikibot.net.metrics

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.math.abs

/**
 * Counts what a bot does, for a dashboard to read.
 *
 * It holds counters, which only go up; gauges, which say how many of something there are now; and histograms,
 * which count how long things took into [buckets]. Each is known by its name and its labels, and recording
 * into one is safe from any thread. A label's value has to come from a small fixed set, such as an API
 * action, a kind of request or how a run ended, and never be a title or a user name: every distinct set of
 * labels is a series of its own, kept for as long as the registry is.
 *
 * [snapshot] is for code to read. [prometheusText] is for anything that scrapes the Prometheus text format,
 * served by whatever HTTP server the bot already has, since the library serves none.
 *
 * What the library records into one: [MetricsListener] counts a client's requests, `outcomes` and `finished`
 * in `kwikibot-bot` a run's pages and stops, and `observe` in `kwikibot-fleet` a fleet's runs.
 *
 * @param buckets the upper bounds of each histogram's buckets, besides the one that has none. Seconds, for
 *   the histograms the library records.
 */
@OptIn(ExperimentalAtomicApi::class)
public class Metrics(buckets: List<Double> = DEFAULT_BUCKETS) {

    init {
        require(buckets.all { it.isFinite() }) { "a bucket's bound has to be a finite number" }
    }

    private val bounds: List<Double> = buckets.distinct().sorted()

    private val registry = AtomicReference(Registry(emptyMap(), emptyMap()))

    /** Adds [by] to the counter [name] with [labels]. A counter only goes up, so [by] cannot be negative. */
    public fun count(name: String, vararg labels: Pair<String, String>, by: Double = 1.0) {
        require(by >= 0.0) { "a counter only goes up, so $name cannot be counted by $by" }
        value(name, labels, Kind.COUNTER).add(by)
    }

    /** Sets the gauge [name] with [labels] to [value]. */
    public fun gauge(name: String, vararg labels: Pair<String, String>, value: Double) {
        value(name, labels, Kind.GAUGE).set(value)
    }

    /** Moves the gauge [name] with [labels] by [by], up or down. */
    public fun adjust(name: String, vararg labels: Pair<String, String>, by: Double) {
        value(name, labels, Kind.GAUGE).add(by)
    }

    /** Records [value] into the histogram [name] with [labels]: its count, its sum, and its bucket. */
    public fun observe(name: String, vararg labels: Pair<String, String>, value: Double) {
        val distribution = series(name, labels, Kind.HISTOGRAM) as Series.Distribution
        distribution.record(value)
    }

    /** Every series as it stands, ordered by name and then labels. */
    public fun snapshot(): MetricsSnapshot =
        MetricsSnapshot(
            registry
                .load()
                .series
                .entries
                .sortedWith(compareBy<Map.Entry<Key, Series>> { it.key.name }.thenBy { it.key.order })
                .map { [key, series] -> series.sample(key) }
        )

    /**
     * Every series in the Prometheus text exposition format, version 0.0.4: a `# TYPE` line for each name, a
     * `# HELP` line for each the library records, then one line per series, in the order of [snapshot].
     */
    public fun prometheusText(): String = buildString {
        for ([name, samples] in snapshot().samples.groupBy { it.name }) {
            HELP[name]?.let { appendLine("# HELP $name ${it.replace("\\", "\\\\").replace("\n", "\\n")}") }
            appendLine("# TYPE $name ${samples.first().kindName()}")
            for (sample in samples) {
                when (sample) {
                    is MetricSample.Counter -> line(name, sample.labels, sample.value.text())
                    is MetricSample.Gauge -> line(name, sample.labels, sample.value.text())
                    is MetricSample.Histogram -> histogram(sample)
                }
            }
        }
    }

    private fun StringBuilder.histogram(sample: MetricSample.Histogram) {
        for (bucket in sample.buckets) {
            line(
                "${sample.name}_bucket",
                sample.labels + (BOUND to bucket.upperBound.text()),
                "${bucket.count}",
            )
        }
        line("${sample.name}_sum", sample.labels, sample.sum.text())
        line("${sample.name}_count", sample.labels, "${sample.count}")
    }

    private fun StringBuilder.line(name: String, labels: Map<String, String>, value: String) {
        append(name)
        if (labels.isNotEmpty()) {
            append(
                labels.entries.joinToString(",", "{", "}") { [label, text] -> "$label=\"${text.escaped()}\"" }
            )
        }
        append(' ')
        appendLine(value)
    }

    private fun value(name: String, labels: Array<out Pair<String, String>>, kind: Kind): Series.Value =
        series(name, labels, kind) as Series.Value

    /** The series of [name] with [labels], made on first use as a [kind], which every use has to agree on. */
    private fun series(name: String, labels: Array<out Pair<String, String>>, kind: Kind): Series {
        val key = Key(name, labels.sortedBy { it.first })
        while (true) {
            val current = registry.load()
            current.series[key]?.let {
                if (current.kinds[name] == kind) return it
            }
            val known = current.kinds[name]
            require(known == null || known == kind) {
                "$name is a ${known?.text}, so it cannot be used as a ${kind.text}"
            }
            check(key)
            if (kind == Kind.HISTOGRAM) require(labels.none { it.first == BOUND }) { "$BOUND names a bucket" }
            val made = if (kind == Kind.HISTOGRAM) Series.Distribution(bounds) else Series.Value(kind)
            val next = Registry(current.series + (key to made), current.kinds + (name to kind))
            if (registry.compareAndSet(current, next)) return made
        }
    }

    private fun check(key: Key) {
        require(NAME.matches(key.name)) { "'${key.name}' is not a metric name" }
        for ([label, _] in key.labels) {
            require(LABEL.matches(label) && !label.startsWith("__")) { "'$label' is not a label name" }
        }
        require(key.labels.map { it.first }.distinct().size == key.labels.size) {
            "${key.name} is given the same label twice"
        }
    }

    private fun MetricSample.kindName(): String =
        when (this) {
            is MetricSample.Counter -> Kind.COUNTER.text
            is MetricSample.Gauge -> Kind.GAUGE.text
            is MetricSample.Histogram -> Kind.HISTOGRAM.text
        }

    private class Registry(val series: Map<Key, Series>, val kinds: Map<String, Kind>)

    private data class Key(val name: String, val labels: List<Pair<String, String>>) {
        val order: String
            get() = labels.joinToString("\u0000") { "${it.first}=${it.second}" }
    }

    private enum class Kind(val text: String) {
        COUNTER("counter"),
        GAUGE("gauge"),
        HISTOGRAM("histogram"),
    }

    private sealed class Series {
        abstract fun sample(key: Key): MetricSample

        /** The number a counter or a gauge holds, kept as its bits so it can be swapped whole. */
        class Value(private val kind: Kind) : Series() {
            private val bits = AtomicLong(0.0.toRawBits())

            val current: Double
                get() = Double.fromBits(bits.load())

            fun set(value: Double) = bits.store(value.toRawBits())

            fun add(by: Double) {
                while (true) {
                    val old = bits.load()
                    if (bits.compareAndSet(old, (Double.fromBits(old) + by).toRawBits())) return
                }
            }

            override fun sample(key: Key): MetricSample =
                if (kind == Kind.GAUGE) {
                    MetricSample.Gauge(key.name, key.labels.toMap(), current)
                } else {
                    MetricSample.Counter(key.name, key.labels.toMap(), current)
                }
        }

        /**
         * How many values fell at or below each bound and above the one before, the last bucket having none.
         */
        class Distribution(private val bounds: List<Double>) : Series() {
            private val counts = Array(bounds.size + 1) { AtomicLong(0L) }
            private val sum = Value(Kind.GAUGE)

            fun record(value: Double) {
                val index = bounds.indexOfFirst { value <= it }.let { if (it < 0) bounds.size else it }
                val _ = counts[index].fetchAndAdd(1L)
                sum.add(value)
            }

            override fun sample(key: Key): MetricSample {
                val each = counts.map { it.load() }
                val cumulative = each.runningReduce(Long::plus)
                val buckets = cumulative.mapIndexed { index, count ->
                    MetricSample.Histogram.Bucket(bounds.getOrElse(index) { Double.POSITIVE_INFINITY }, count)
                }
                return MetricSample.Histogram(
                    key.name,
                    key.labels.toMap(),
                    cumulative.last(),
                    sum.current,
                    buckets,
                )
            }
        }
    }

    /** The bounds a registry's histograms have unless it is given others. */
    public companion object {
        /** Five milliseconds to ten seconds, which spans a quick read to a slow save. */
        public val DEFAULT_BUCKETS: List<Double> =
            listOf(0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0, 10.0)

        private const val BOUND = "le"
        private const val LARGEST_WHOLE = 1e15

        private val NAME = Regex("""[a-zA-Z_:][a-zA-Z0-9_:]*""")
        private val LABEL = Regex("""[a-zA-Z_][a-zA-Z0-9_]*""")

        private val HELP =
            mapOf(
                "kwikibot_requests_total" to "Requests a wiki answered or failed, by API action and kind.",
                "kwikibot_request_seconds" to
                    "How long requests took, from being asked for to being done with.",
                "kwikibot_retries_total" to "Requests sent again, by what went wrong.",
                "kwikibot_wait_seconds_total" to "Seconds spent waiting before retries, by why.",
                "kwikibot_relogins_total" to "Dropped sessions restored by logging in again.",
                "kwikibot_cache_hits_total" to "Requests a response cache answered.",
                "kwikibot_failures_total" to "Requests that failed for good, by kind of error.",
                "kwikibot_pages_total" to "Pages a run handled, by outcome.",
                "kwikibot_edits_total" to "Edits a run saved.",
                "kwikibot_run_stops_total" to "Runs that stopped early, by reason.",
                "kwikibot_runs_total" to "Fleet runs that ended, by bot and status.",
                "kwikibot_runs_running" to "Fleet runs being worked on or waiting for an answer, by bot.",
            )

        private fun Double.text(): String =
            when {
                isNaN() -> "NaN"
                this == Double.POSITIVE_INFINITY -> "+Inf"
                this == Double.NEGATIVE_INFINITY -> "-Inf"
                this % 1.0 == 0.0 && abs(this) < LARGEST_WHOLE -> toLong().toString()
                else -> toString()
            }

        private fun String.escaped(): String =
            replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
    }
}

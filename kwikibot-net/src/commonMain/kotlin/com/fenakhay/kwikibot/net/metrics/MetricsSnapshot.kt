package com.fenakhay.kwikibot.net.metrics

/** One series of a [Metrics] registry, as it stood when a snapshot was taken. */
public sealed interface MetricSample {
    /** What the series is called. */
    public val name: String

    /** What tells it apart from the other series of its name. */
    public val labels: Map<String, String>

    /** A count that only goes up. */
    public data class Counter(
        override val name: String,
        override val labels: Map<String, String>,
        /** How much has been counted. */
        val value: Double,
    ) : MetricSample

    /** How many of something there are now. */
    public data class Gauge(
        override val name: String,
        override val labels: Map<String, String>,
        /** The value it was last set or moved to. */
        val value: Double,
    ) : MetricSample

    /** How the values recorded into a histogram are spread. */
    public data class Histogram(
        override val name: String,
        override val labels: Map<String, String>,
        /** How many values were recorded. */
        val count: Long,
        /** What they add up to. */
        val sum: Double,
        /** How many fell at or below each bound, the last being unbounded and so holding [count]. */
        val buckets: List<Bucket>,
    ) : MetricSample {

        /** How many values fell at or below [upperBound]. */
        public data class Bucket(
            /** The bound, which is infinite for the last bucket. */
            val upperBound: Double,
            /** How many values fell at or below it. */
            val count: Long,
        )
    }
}

/**
 * Every series of a [Metrics] registry at one moment, ordered by name and then labels.
 *
 * Each series is read on its own, so a snapshot taken while something records may hold one series before a
 * change and another after it.
 */
public class MetricsSnapshot(
    /** The series. */
    public val samples: List<MetricSample>
) {

    /** The value of the counter or gauge [name] with exactly [labels], or 0 when it has not been recorded. */
    public fun value(name: String, vararg labels: Pair<String, String>): Double {
        val wanted = labels.toMap()
        return when (val sample = samples.firstOrNull { it.name == name && it.labels == wanted }) {
            is MetricSample.Counter -> sample.value
            is MetricSample.Gauge -> sample.value
            else -> 0.0
        }
    }

    /** What the counter or gauge [name] adds up to over every set of labels it has. */
    public fun total(name: String): Double =
        samples
            .filter { it.name == name }
            .sumOf {
                when (it) {
                    is MetricSample.Counter -> it.value
                    is MetricSample.Gauge -> it.value
                    is MetricSample.Histogram -> 0.0
                }
            }

    /** The histogram [name] with exactly [labels], or `null` when it has not been recorded. */
    public fun histogram(name: String, vararg labels: Pair<String, String>): MetricSample.Histogram? {
        val wanted = labels.toMap()
        return samples.filterIsInstance<MetricSample.Histogram>().firstOrNull {
            it.name == name && it.labels == wanted
        }
    }
}

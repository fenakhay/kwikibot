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

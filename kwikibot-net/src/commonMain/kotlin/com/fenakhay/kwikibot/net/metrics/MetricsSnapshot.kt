package com.fenakhay.kwikibot.net.metrics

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

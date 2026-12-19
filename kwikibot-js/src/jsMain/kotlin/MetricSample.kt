import com.fenakhay.kwikibot.net.metrics.MetricSample as ClientMetricSample

/** One series of a registry. */
@JsExport
public class MetricSample internal constructor(private val sample: ClientMetricSample) {

    /** What the series is called. */
    public val name: String
        get() = sample.name

    /** What tells it apart from the other series of its name. */
    public val labels: Record<String, String>
        get() = sample.labels.toRecord { it }

    /** `"counter"`, `"gauge"` or `"histogram"`. */
    public val kind: MetricKind
        get() =
            when (sample) {
                is ClientMetricSample.Counter -> "counter"
                is ClientMetricSample.Gauge -> "gauge"
                is ClientMetricSample.Histogram -> "histogram"
            }.unsafeCast<MetricKind>()

    /** A counter's count, a gauge's value, or what a histogram's values add up to. */
    public val value: Double
        get() =
            when (sample) {
                is ClientMetricSample.Counter -> sample.value
                is ClientMetricSample.Gauge -> sample.value
                is ClientMetricSample.Histogram -> sample.sum
            }

    /** On a histogram, how many values were recorded; `null` otherwise. */
    public val count: Double?
        get() = (sample as? ClientMetricSample.Histogram)?.count?.toDouble()

    /**
     * On a histogram, how many values fell at or below each bound, the last being `Infinity`; `null`
     * otherwise.
     */
    public val buckets: Array<HistogramBucket>?
        get() =
            (sample as? ClientMetricSample.Histogram)
                ?.buckets
                ?.map { HistogramBucket(it.upperBound, it.count.toDouble()) }
                ?.toTypedArray()
}

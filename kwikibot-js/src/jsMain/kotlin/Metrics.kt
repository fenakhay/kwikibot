import com.fenakhay.kwikibot.bot.run.finished
import com.fenakhay.kwikibot.bot.run.outcomes
import com.fenakhay.kwikibot.fleet.observe
import com.fenakhay.kwikibot.net.metrics.MetricSample as ClientMetricSample
import com.fenakhay.kwikibot.net.metrics.Metrics as ClientMetrics
import com.fenakhay.kwikibot.net.metrics.MetricsListener
import com.fenakhay.kwikibot.net.metrics.MetricsSnapshot as ClientMetricsSnapshot
import com.fenakhay.kwikibot.net.transport.TransportListener

/**
 * Counts what a bot does, for a dashboard to read, from a client's requests, a run's pages and a fleet's
 * runs. [prometheusText] is the Prometheus text format, for whatever HTTP server the bot has to serve; the
 * package serves none.
 *
 * - [listener], as `connect`'s `listener` option, counts `kwikibot_requests_total{action,kind}`, the
 *   histogram `kwikibot_request_seconds`, `kwikibot_retries_total{reason}`,
 *   `kwikibot_wait_seconds_total{why}`, `kwikibot_relogins_total`, `kwikibot_cache_hits_total` and
 *   `kwikibot_failures_total{error}`.
 * - [outcomes], as a run's `onOutcome`, counts `kwikibot_pages_total{outcome}` and `kwikibot_edits_total`;
 *   [finished], as its `onFinished`, counts `kwikibot_run_stops_total{reason}`.
 * - [observe] counts a fleet's `kwikibot_runs_total{bot,status}` and the gauge `kwikibot_runs_running{bot}`.
 */
@JsExport
public class Metrics internal constructor() {

    internal val metrics: ClientMetrics = ClientMetrics()

    /**
     * What `connect`'s `listener` option takes to count a client's requests. `joinListeners` gives it beside
     * a listener of one's own.
     */
    public val listener: ListenerOptions = listenerOptionsOf(MetricsListener(metrics))

    /** An `onOutcome` that counts a run's pages as they finish, and each edit saved. */
    public fun outcomes(): (outcome: PageOutcome) -> Unit {
        val count = metrics.outcomes()
        return { outcome -> count(outcome.outcome) }
    }

    /**
     * An `onFinished` that counts a run that stopped early by why, one stopped before it read anything too.
     */
    public fun finished(): (report: BotReport) -> Unit {
        val count = metrics.finished()
        return { report -> count(report.report) }
    }

    /**
     * Counts [fleet]'s runs from now until it is closed: each that ends by its bot and its status, and how
     * many of each bot's are being worked on or waiting for an answer.
     */
    public fun observe(fleet: Fleet) {
        val _ = metrics.observe(fleet.fleet, fleet.scope)
    }

    /** Every series as it stands, ordered by name and then labels. */
    public fun snapshot(): MetricsSnapshot = MetricsSnapshot(metrics.snapshot())

    /** Every series in the Prometheus text exposition format, version 0.0.4. */
    public fun prometheusText(): String = metrics.prometheusText()
}

/** A registry to count what a bot does into. */
@JsExport public fun createMetrics(): Metrics = Metrics()

/** Every series of a registry at one moment. */
@JsExport
public class MetricsSnapshot internal constructor(private val snapshot: ClientMetricsSnapshot) {

    /** The series, ordered by name and then labels. */
    public val samples: Array<MetricSample>
        get() = snapshot.samples.map(::MetricSample).toTypedArray()

    /**
     * The value of the counter or gauge [name] with exactly [labels], none unless given, or 0 when it has
     * none.
     */
    public fun value(name: String, labels: Record<String, String>? = null): Double =
        snapshot.value(name, *labels?.toMap().orEmpty().toList().toTypedArray())

    /** What the counter or gauge [name] adds up to over every set of labels it has. */
    public fun total(name: String): Double = snapshot.total(name)
}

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

/** How many of a histogram's values fell at or below [upperBound]. */
@JsExport
public class HistogramBucket
internal constructor(
    /** The bound, `Infinity` for the last bucket. */
    public val upperBound: Double,
    /** How many values fell at or below it. */
    public val count: Double,
)

private val nativeListeners: dynamic = js("new WeakMap()")

/** An object standing for [listener] where a listener's options are taken. */
private fun listenerOptionsOf(listener: TransportListener): ListenerOptions {
    val options: dynamic = js("({})")
    nativeListeners.set(options, listener)
    return options.unsafeCast<ListenerOptions>()
}

/**
 * One listener that tells each of [listeners] everything, in order, for `connect`'s `listener` option: a
 * `Metrics`'s `listener` beside one of one's own, say.
 */
@JsExport
public fun joinListeners(listeners: Array<ListenerOptions>): ListenerOptions =
    listenerOptionsOf(TransportListener.of(*listeners.map(::transportListenerOf).toTypedArray()))

/** The listener [options] stands for: the one [listenerOptionsOf] made it for, or its own functions. */
internal fun transportListenerOf(options: ListenerOptions): TransportListener =
    nativeListeners.get(options).unsafeCast<TransportListener?>() ?: listenerOf(options)

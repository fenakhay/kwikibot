import com.fenakhay.kwikibot.net.metrics.MetricsSnapshot as ClientMetricsSnapshot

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

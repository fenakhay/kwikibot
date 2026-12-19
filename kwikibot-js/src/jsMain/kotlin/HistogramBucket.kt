/** How many of a histogram's values fell at or below [upperBound]. */
@JsExport
public class HistogramBucket
internal constructor(
    /** The bound, `Infinity` for the last bucket. */
    public val upperBound: Double,
    /** How many values fell at or below it. */
    public val count: Double,
)

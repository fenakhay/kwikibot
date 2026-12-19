/** One page a run changed, or would change. */
@JsExport
public class Change
internal constructor(
    /** The page's title. */
    public val title: String,
    /** The change as a unified diff. */
    public val diff: String,
    /** The revision saved, or `null` when the run did not save it. */
    public val revision: Double?,
)

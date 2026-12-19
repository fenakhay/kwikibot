/** One page, and one thing an extension says about it. */
@JsExport
public class PageValue
internal constructor(
    /** The page. */
    public val title: String,
    /** What the extension says. */
    public val value: String,
)

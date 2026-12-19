/** One page, and the pages that point at it. */
@JsExport
public class RelatedPages
internal constructor(
    /** The page. */
    public val title: String,
    /** The titles pointing at it. */
    public val pages: Array<String>,
)

/** One page a run could not do. */
@JsExport
public class Problem
internal constructor(
    /** The page's title. */
    public val title: String,
    /** `"refused"` when the wiki refused the edit, `"failed"` when the wiki could not serve the page. */
    public val kind: ProblemKind,
    /** What went wrong. */
    public val detail: String,
)

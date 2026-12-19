/** Thrown by `skipPage` to abandon one page with a reason. */
@JsExport
public class SkipPageError(
    /** Why the page was left alone, which the outcome records. */
    public val reason: String
) : Throwable(reason)

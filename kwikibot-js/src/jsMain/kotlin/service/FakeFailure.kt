/** The error every edit of a fake wiki fails with, as a wiki would say it in its answer. */
@JsExport
public external interface FakeFailure {
    /**
     * The wiki's code, which decides the error, such as `"readonly"`, `"blocked"` or `"internal_api_error"`.
     */
    public val code: String

    /** What the wiki says. */
    public val info: String?
}

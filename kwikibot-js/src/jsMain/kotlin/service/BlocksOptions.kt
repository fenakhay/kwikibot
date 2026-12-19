import kotlin.js.Date

/** The options of `blocks`. */
@JsExport
public external interface BlocksOptions {
    /** Only these targets, which is cheaper than listing and filtering. */
    public val users: Array<String>?

    /**
     * Which kinds to include, from `"account"`, `"ip"`, `"range"` and `"temp"`: each is required, or left out
     * with a leading `!`, such as `["!temp"]`.
     */
    public val show: Array<BlockFilter>?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /** How many to give before stopping. */
    public val limit: Int?
}

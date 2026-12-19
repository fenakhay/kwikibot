import kotlin.js.Date

/** The options of `contributions`. */
@JsExport
public external interface ContributionsOptions {
    /** Only edits in these namespaces, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /**
     * Filters the wiki applies, from `"minor"`, `"new"`, `"top"`, `"patrolled"` and `"autopatrolled"`: each
     * is required, or left out with a leading `!`, such as `["new", "!minor"]`.
     */
    public val show: Array<ContributionFilter>?

    /** Only edits carrying this change tag. */
    public val tag: String?

    /** How many to give before stopping. */
    public val limit: Int?
}

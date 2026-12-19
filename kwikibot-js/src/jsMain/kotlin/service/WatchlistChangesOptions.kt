import kotlin.js.Date

/** The options of `watchlistChanges`. */
@JsExport
public external interface WatchlistChangesOptions {
    /** Which namespaces to watch, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /**
     * Which kinds to include, from `"edit"`, `"new"`, `"log"`, `"categorize"` and `"external"`. Every kind
     * unless given.
     */
    public val types: Array<ChangeType>?

    /** Constrains the flags: each is required, or left out with a leading `!`, such as `["!bot"]`. */
    public val show: Array<WatchlistFilter>?

    /** Whether to give every revision in the window rather than only the latest per page. */
    public val allRevisions: Boolean?

    /** `"newest-first"`, the default, or `"oldest-first"`. */
    public val order: TimeOrder?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /** How many to give before stopping. */
    public val limit: Int?
}

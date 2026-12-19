import kotlin.js.Date

/** The options of `recentChanges`. */
@JsExport
public external interface RecentChangesOptions {
    /** Which namespaces to watch, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /**
     * Which kinds to include, from `"edit"`, `"new"`, `"log"`, `"categorize"` and `"external"`. Every kind
     * unless given.
     */
    public val types: Array<ChangeType>?

    /** Only this account's changes. */
    public val user: String?

    /**
     * Constrains the flags: each is required, or left out with a leading `!`. `["!bot"]` leaves out edits
     * flagged as a bot's, which is usually what a bot watching for human activity wants.
     */
    public val show: Array<RecentChangeFilter>?

    /** Only changes carrying this change tag. */
    public val tag: String?

    /** Whether to give only changes that are still the newest revision of their page. */
    public val topOnly: Boolean?

    /** `"newest-first"`, the default, or `"oldest-first"`. */
    public val order: TimeOrder?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /** How many to give before stopping. */
    public val limit: Int?
}

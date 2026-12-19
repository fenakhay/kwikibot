import kotlin.js.Date

/** The options of `events`. */
@JsExport
public external interface LogEventsOptions {
    /**
     * The log to read, such as `"block"`, `"move"`, `"delete"`, `"upload"` or `"newusers"`. Every log unless
     * given.
     */
    public val type: String?

    /** A specific action, such as `"move/move_redir"`. It already names its log, so it wins over [type]. */
    public val action: String?

    /** Only this account's entries. */
    public val user: String?

    /** Only entries about this page. */
    public val page: String?

    /** Only entries about pages in these namespaces, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /** `"newest-first"`, the default, or `"oldest-first"`. */
    public val order: TimeOrder?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /** How many to give before stopping. */
    public val limit: Int?
}

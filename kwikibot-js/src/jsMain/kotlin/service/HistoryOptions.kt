import kotlin.js.Date

/** The options of `history`. */
@JsExport
public external interface HistoryOptions {
    /** `"newest-first"`, the default, or `"oldest-first"`. */
    public val order: TimeOrder?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /** Only this account's revisions. */
    public val user: String?

    /** Leave out this account's revisions. */
    public val excludeUser: String?

    /** How many to give before stopping. */
    public val limit: Int?
}

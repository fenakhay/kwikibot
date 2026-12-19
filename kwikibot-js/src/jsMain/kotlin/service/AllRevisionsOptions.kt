import kotlin.js.Date

/** The options of `allRevisions` and `allDeletedRevisions`. */
@JsExport
public external interface AllRevisionsOptions {
    /** Only revisions in these namespaces, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /** Only this account's revisions. */
    public val user: String?

    /** `"newest-first"`, the default, or `"oldest-first"`. */
    public val order: TimeOrder?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /** How many to give before stopping. */
    public val limit: Int?
}

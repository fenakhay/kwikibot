import kotlin.js.Date

/** The options of `abuseLog`. */
@JsExport
public external interface AbuseLogOptions {
    /**
     * Only entries of these filters, by id: `"12"`, or `"global-12"` for a filter the central wiki defines
     * for every wiki. Every filter unless given.
     */
    public val filters: Array<String>?

    /** Only entries of this account or IP address. */
    public val user: String?

    /** Only entries about this page. */
    public val page: String?

    /** `"newest-first"`, the default, or `"oldest-first"`. */
    public val order: TimeOrder?

    /** Where in time to begin. */
    public val start: Date?

    /** Where in time to stop. */
    public val end: Date?

    /**
     * What to read about each, from `"ids"`, always read, `"filter"`, `"user"`, `"page"`, `"action"`,
     * `"details"`, `"result"`, `"timestamp"`, `"hidden"` and `"revision"`. All but `"details"` unless given,
     * which needs the `abusefilter-log-detail` right.
     */
    public val properties: Array<AbuseLogProperty>?

    /** How many to give before stopping. */
    public val limit: Int?
}

/** The options of `abuseFilters`. */
@JsExport
public external interface AbuseFiltersOptions {
    /**
     * Which filters, by state: each of `"enabled"`, `"deleted"`, `"private"`, `"protected"` and
     * `"suppressed"` that has to hold, or with a leading `!` that must not.
     */
    public val show: Array<Negatable<AbuseFilterState>>?

    /**
     * What to read about each, from `"id"`, always read, `"description"`, `"pattern"`, `"actions"`, `"hits"`,
     * `"comments"`, `"last-editor"`, `"last-edit-time"`, `"flags"` and the deprecated `"status"`,
     * `"private"`, `"protected"` and `"suppressed"`. The id, description, actions and flags unless given.
     */
    public val properties: Array<AbuseFilterProperty>?

    /** `"lowest-id-first"`, the default, or `"highest-id-first"`. */
    public val order: AbuseFilterOrder?

    /** How many to give before stopping. */
    public val limit: Int?
}

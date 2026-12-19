/** The options of `search`. */
@JsExport
public external interface SearchOptions {
    /** Which namespaces to search, by number, the main one unless given. */
    public val namespaces: Array<Int>?

    /** Which part of a page to look at: `"text"`, the default, `"title"` or `"near-match"`. */
    public val scope: SearchScope?

    /**
     * The order: `"relevance"`, the default, `"last-edit-descending"`, `"last-edit-ascending"`,
     * `"created-descending"`, `"created-ascending"` or `"title"`.
     */
    public val sort: SearchSort?

    /** How many to give before stopping. */
    public val limit: Int?
}

/** The options of `categoryMembers`. */
@JsExport
public external interface CategoryMembersOptions {
    /** What to list: `"page"`, the default, `"subcategory"` or `"file"`. */
    public val type: CategoryMemberType?

    /** Only members in these namespaces, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /**
     * The order: `"sortkey"`, the default, which is what a reader sees, or `"timestamp"`, by when each joined
     * the category, newest last.
     */
    public val sort: CategorySort?

    /** The sort key to begin at. */
    public val startSortKey: String?

    /** How many to give before stopping. */
    public val limit: Int?
}

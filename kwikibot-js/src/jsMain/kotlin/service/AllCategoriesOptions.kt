/** The options of `allCategories`. */
@JsExport
public external interface AllCategoriesOptions {
    /** The category to start at, inclusive. */
    public val from: String?

    /** The category to stop at, inclusive. */
    public val to: String?

    /** Only categories beginning with this. */
    public val prefix: String?

    /** Only categories with at least this many members. */
    public val min: Int?

    /** Only categories with at most this many members. */
    public val max: Int?

    /** How many to give before stopping. */
    public val limit: Int?
}

/** The options of `allPages`. */
@JsExport
public external interface AllPagesOptions {
    /** Which namespace to walk, by number, the main one unless given. */
    public val namespace: Int?

    /** The title to start at, inclusive. */
    public val from: String?

    /** The title to stop at, inclusive. Without it the walk runs to the end of the namespace. */
    public val to: String?

    /** Only titles beginning with this. */
    public val prefix: String?

    /** Whether to walk backwards, in which case [from] is the later title and [to] the earlier one. */
    public val descending: Boolean?

    /** `"all"`, the default, `"only-redirects"` or `"no-redirects"`. */
    public val redirects: RedirectFilter?

    /** How many to give before stopping. */
    public val limit: Int?
}

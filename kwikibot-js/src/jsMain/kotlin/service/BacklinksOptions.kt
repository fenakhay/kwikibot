/** The options of `backlinks`. */
@JsExport
public external interface BacklinksOptions {
    /** Only pages in these namespaces, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /**
     * Whether to read pages that link through a redirect too, as well as the redirect, `true` unless given.
     */
    public val includeRedirects: Boolean?

    /** How many to give before stopping. */
    public val limit: Int?
}

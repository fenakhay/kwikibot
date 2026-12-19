/** The options of `externalLinkUsage`. */
@JsExport
public external interface ExternalLinkUsageOptions {
    /**
     * The protocol, such as `"https"`, which the wiki indexes apart: a page linking to `http://example.org`
     * is not found by a search for the `https` form.
     */
    public val protocol: String?

    /** Only pages in these namespaces, by number. Every namespace unless given. */
    public val namespaces: Array<Int>?

    /** How many to give before stopping. */
    public val limit: Int?
}

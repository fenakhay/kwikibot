/** What a pageviews client is made with. */
@JsExport
public external interface PageviewsOptions {
    /** Where the API is served, Wikimedia's unless given. */
    public val baseUrl: String?

    /** How often to ask again, and how long to wait, while the API is busy or failing. */
    public val retry: RetryOptions?

    /** Who to say is asking; the library's name with the contact unless given. */
    public val userAgent: UserAgent?
}

/** What an event stream client is made with. */
@JsExport
public external interface EventStreamsOptions {
    /** Where the streams are served, Wikimedia's unless given. */
    public val baseUrl: String?

    /** How often to try again, and how long to wait, when a connection fails. */
    public val retry: RetryOptions?

    /** Who to say is asking; the library's name with the contact unless given. */
    public val userAgent: UserAgent?
}

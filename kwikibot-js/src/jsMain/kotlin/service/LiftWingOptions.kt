/** What a LiftWing client is made with. */
@JsExport
public external interface LiftWingOptions {
    /** Where the models are served, Wikimedia's gateway unless given. */
    public val baseUrl: String?

    /** How often to ask again, and how long to wait, while LiftWing is busy or failing. */
    public val retry: RetryOptions?

    /** Who to say is asking; the library's name with the contact unless given. */
    public val userAgent: UserAgent?

    /**
     * An OAuth 2.0 access token, sent as `Authorization: Bearer` with every request, which raises the rate
     * limit from 50,000 requests an hour to 100,000. None unless given.
     */
    public val accessToken: String?
}

/** What a query service client is made with. */
@JsExport
public external interface SparqlClientOptions {
    /** The query service, Wikidata's unless given. */
    public val endpoint: String?

    /** How the service is told who is asking; nothing unless given. */
    public val auth: SparqlAuth?

    /** How often to ask again, and how long to wait, while the service says it is busy. */
    public val retry: RetryOptions?

    /** Who to say is asking; the library's name with the contact unless given. */
    public val userAgent: UserAgent?
}

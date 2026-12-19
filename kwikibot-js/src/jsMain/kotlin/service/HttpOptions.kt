/** How a client's connections are managed. */
@JsExport
public external interface HttpOptions {
    /** How many requests may be in flight at once, to every wiki the client opens; 3 unless given. */
    public val maxConcurrentRequests: Int?

    /** How many idle connections are kept open for reuse; 32 unless given. fetch manages its own. */
    public val maxIdleConnections: Int?

    /** How long a request may take before giving up, in milliseconds; 60000 unless given. */
    public val timeout: Double?
}

/** Everything a wiki can be opened with beyond its server. */
@JsExport
public external interface ConnectOptions {
    /** Who to log in as, a `BotPassword` or an `OAuth2`. Anonymous unless given. */
    public val login: BotPassword?

    /** Where `api.php` is under the server, `"/w"` unless given. */
    public val scriptPath: String?

    /** Whether to speak HTTPS, `true` unless given. Off only for a local test wiki. */
    public val secure: Boolean?

    /** Identifies the bot to operators; the library's name with the contact unless given. */
    public val userAgent: UserAgent?

    /** How fast requests may go out. */
    public val throttle: ThrottleOptions?

    /** How failed requests are retried. */
    public val retry: RetryOptions?

    /**
     * The replication lag in seconds above which a wiki should defer requests; 5 unless given, as Wikimedia
     * asks. `null` leaves the parameter out, which only makes sense for a self-hosted wiki.
     */
    public val maxlag: Int?

    /** Where read responses are remembered, such as a `DiskCache`. Nowhere unless given. */
    public val cache: ResponseCache?

    /** Hears each warning a wiki attaches to an answer. Unless given, each distinct one is logged once. */
    public val onWarning: ((warning: ApiWarning) -> Unit)?

    /** How many times in ten minutes a dropped session is restored by logging in again; 3 unless given. */
    public val relogins: Int?

    /** How the client's connections are managed. */
    public val http: HttpOptions?

    /** Hears what the client does on the bot's behalf. */
    public val listener: ListenerOptions?

    /**
     * Records every request and its answer to a file, or answers them from one, for a test: a `Cassette`.
     * Straight to the network unless given.
     */
    public val cassette: Cassette?
}

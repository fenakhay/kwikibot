/** What a configuration is made of, as `createBotConfig` takes it. */
@JsExport
public external interface BotConfigInit {
    /** How the bot identifies itself. */
    public val bot: BotIdentity

    /** Which wiki to work on unless a command says otherwise. */
    public val wiki: WikiSelection?

    /** How fast requests may go out. */
    public val throttle: ThrottleSettings?

    /** A bot-password login. */
    public val login: LoginSettings?

    /** Where read responses are remembered; nowhere unless given. */
    public val cache: CacheSettings?

    /** The replication lag above which a wiki should defer requests, in seconds; 5 unless given. */
    public val maxlag: Int?

    /** An OAuth 2.0 login. */
    public val oauth: OAuthSettings?

    /** An OAuth 1.0a login. */
    public val oauth1: OAuth1Settings?

    /** How a bot run reads and writes. */
    public val run: RunSettings?

    /** How many connections the client keeps to the wiki, and how long a request may take. */
    public val http: HttpSection?

    /** How failed requests and lost sessions are retried. */
    public val retry: RetrySettings?
}

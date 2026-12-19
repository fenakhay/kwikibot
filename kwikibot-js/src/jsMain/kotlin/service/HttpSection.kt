import com.fenakhay.kwikibot.bot.BotConfig as ClientBotConfig

/** How many requests the client has in flight, and how long a request may take. */
@JsExport
public class HttpSection(
    /** How many requests may be in flight at once, to every wiki together; 3 unless given. */
    public val maxConcurrentRequests: Int = ClientBotConfig.HttpSection().maxConcurrentRequests,
    /** How many idle connections are kept for reuse. */
    public val maxIdleConnections: Int = ClientBotConfig.HttpSection().maxIdleConnections,
    /** How long connecting, a request and a silent socket may each take; `"60s"` unless given. */
    public val timeout: String = "60s",
)

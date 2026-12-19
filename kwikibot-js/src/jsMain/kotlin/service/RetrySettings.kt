import com.fenakhay.kwikibot.bot.BotConfig as ClientBotConfig

/** How failed requests and lost sessions are retried. Anything left out keeps the client's default. */
@JsExport
public class RetrySettings(
    /** How many times a request may be retried before its failure is raised. */
    public val maxRetries: Int? = null,
    /** The wait before the first retry, such as `"1s"`. It doubles each time. */
    public val initialDelay: String? = null,
    /** The longest any wait may be. */
    public val maxDelay: String? = null,
    /** How many times in ten minutes a lost session is logged back into; 0 for never. */
    public val relogins: Int = ClientBotConfig.RetrySettings().relogins,
)

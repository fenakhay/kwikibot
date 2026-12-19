import com.fenakhay.kwikibot.bot.BotConfig as ClientBotConfig

/**
 * An OAuth 1.0a login: an owner-only consumer's key and secret and its access token and secret, each read
 * from an environment variable named here, so that none is in the file. Every request is signed.
 */
@JsExport
public class OAuth1Settings(
    /** The variable holding the consumer key; `"KWIKIBOT_OAUTH_CONSUMER_KEY"` unless given. */
    public val consumerKeyEnv: String = ClientBotConfig.OAuth1Settings().consumerKeyEnv,
    /** The variable holding the consumer secret; `"KWIKIBOT_OAUTH_CONSUMER_SECRET"` unless given. */
    public val consumerSecretEnv: String = ClientBotConfig.OAuth1Settings().consumerSecretEnv,
    /** The variable holding the access token; `"KWIKIBOT_OAUTH_ACCESS_TOKEN"` unless given. */
    public val accessTokenEnv: String = ClientBotConfig.OAuth1Settings().accessTokenEnv,
    /** The variable holding the access secret; `"KWIKIBOT_OAUTH_ACCESS_SECRET"` unless given. */
    public val accessSecretEnv: String = ClientBotConfig.OAuth1Settings().accessSecretEnv,
    /** The account the consumer belongs to, for the logs. */
    public val username: String? = null,
    /** Whether a run may go on without it when none of the four is set; not unless given. */
    public val optional: Boolean = false,
)

/** An OAuth 2.0 login: an owner-only consumer's access token, which needs no login round trip. */
@JsExport
public class OAuthSettings(
    /**
     * The name of an environment variable holding the access token; `"KWIKIBOT_OAUTH_TOKEN"` unless given.
     */
    public val tokenEnv: String = "KWIKIBOT_OAUTH_TOKEN",
    /** The account the token belongs to, for the user agent and the logs. */
    public val username: String? = null,
    /** Whether a run may go on without it when [tokenEnv] is not set; not unless given. */
    public val optional: Boolean = false,
)

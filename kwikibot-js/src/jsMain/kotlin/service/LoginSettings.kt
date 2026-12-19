/** Where the account name lives, and where its password does not. */
@JsExport
public class LoginSettings(
    /** The account name, without the bot-password suffix. */
    public val account: String,
    /** The bot password's own name. */
    public val botName: String,
    /** The name of an environment variable holding the bot password; `"KWIKIBOT_PASSWORD"` unless given. */
    public val passwordEnv: String = "KWIKIBOT_PASSWORD",
    /** Whether a run may go on anonymously when [passwordEnv] is not set; not unless given. */
    public val optional: Boolean = false,
)

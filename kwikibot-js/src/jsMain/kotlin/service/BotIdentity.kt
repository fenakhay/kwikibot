/** How the bot identifies itself. Required by the Wikimedia user-agent policy. */
@JsExport
public class BotIdentity(
    /** The bot's name, which goes in the user agent. */
    public val name: String,
    /** A URL or address an operator can be reached at. */
    public val contact: String,
    /** Its version, so an operator can tell two runs apart; `"1.0"` unless given. */
    public val version: String = "1.0",
)

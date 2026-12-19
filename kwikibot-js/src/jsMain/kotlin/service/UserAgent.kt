import com.fenakhay.kwikibot.net.UserAgent as ClientUserAgent

/** The `User-Agent` a bot sends: Wikimedia's policy asks for a name and a way to reach its operator. */
@JsExport
public class UserAgent(
    /** The bot or tool name, such as `"FenaBot"`. */
    public val tool: String,
    /** The tool's version, such as `"1.0"`. */
    public val version: String,
    /** A URL or email address an operator can be reached at. */
    public val contact: String,
) {
    internal val agent: ClientUserAgent = ClientUserAgent(tool, version, contact)

    /** The header's value, in the form Wikimedia's policy asks for. */
    public val headerValue: String
        get() = agent.headerValue

    /** The header's value. */
    override fun toString(): String = agent.toString()
}

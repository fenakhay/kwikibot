import com.fenakhay.kwikibot.net.auth.Credentials

/**
 * An OAuth 2.0 owner-only access token, to log in with. It is a kind of `BotPassword`, so it goes wherever
 * one does: `connect`, `connectWith`, a fleet's `login` and `accounts`.
 *
 * It is sent as a bearer header on every request, with no login round trip. Its [account] is its [username],
 * or `""` when none was given, and its [botName] is `""`.
 */
@JsExport
public class OAuth2(
    /** The bearer token, sent on every request. */
    accessToken: String,
    /** The account the token belongs to, which keeps the answers it is given apart in a cache. */
    public val username: String? = null,
) : BotPassword(username.orEmpty(), "", "") {
    init {
        val _ = Credentials.OAuth2(accessToken, username)
        keepSecret(this, accessToken)
    }

    override val credentials: Credentials
        get() = hideFields(Credentials.OAuth2(secretOf(this), username))
}

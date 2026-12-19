import com.fenakhay.kwikibot.net.auth.Credentials

/**
 * An OAuth 1.0a owner-only consumer, to log in with: its key and secret, and the access token and secret the
 * wiki issued with it. It is a kind of `BotPassword`, so it goes wherever one does: `connect`, `connectWith`,
 * a fleet's `login` and `accounts`, and what `createAccounts` is given.
 *
 * Every request is signed with HMAC-SHA1, with no login round trip, and the signature goes in an
 * `Authorization: OAuth` header. All four values are kept where nothing that looks at this object finds them.
 * Its [account] is its [username], or `""` when none was given, and its [botName] is `""`.
 */
@JsExport
public class OAuth1(
    /** The consumer's key, sent with every request. */
    consumerKey: String,
    /** The consumer's secret, which only keys the signature and is never sent. */
    consumerSecret: String,
    /** The access token, sent with every request. */
    accessToken: String,
    /** The access token's secret, which only keys the signature and is never sent. */
    accessSecret: String,
    /** The account the consumer belongs to, for the logs. */
    public val username: String? = null,
) : BotPassword(username.orEmpty(), "", "") {
    init {
        keepSecret(
            this,
            hideFields(Credentials.OAuth1(consumerKey, consumerSecret, accessToken, accessSecret, username)),
        )
    }

    override val credentials: Credentials
        get() = secretOf(this)
}

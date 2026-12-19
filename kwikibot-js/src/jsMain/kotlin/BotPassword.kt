import com.fenakhay.kwikibot.net.auth.Credentials

/** A bot password from Special:BotPasswords, to log in with. */
@JsExport
public open class BotPassword(
    /** The account the bot password belongs to. */
    public val account: String,
    /** The bot password's name. */
    public val botName: String,
    password: String,
) {
    init {
        keepSecret(this, password)
    }

    internal open val credentials: Credentials
        get() = hideCredentials(Credentials.BotPassword(account, botName, secretOf(this)))
}

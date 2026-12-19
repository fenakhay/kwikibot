/** What a fleet is opened with. */
@JsExport
public external interface FleetOptions {
    /** The wiki's server, such as `"en.wiktionary.org"`. */
    public val server: String

    /** A URL or email address the wiki's operators can reach you at. */
    public val contact: String

    /** Where `api.php` is under the server, `"/w"` unless given. */
    public val scriptPath: String?

    /** The default account. In Node, without one, it is read from `KWIKIBOT_` in the environment. */
    public val login: BotPassword?

    /**
     * Other accounts by name. In Node, a name not here is read from `KWIKIBOT_<NAME>_` in the environment. A
     * browser has no environment, so there it has to be here.
     */
    public val accounts: Record<String, BotPassword>?

    /** A page of the wiki that has to say `false` for bots to save, read once a minute for all of them. */
    public val stopPage: String?

    /**
     * Answers a run's question, told which bot and which run of it asks, and may return a promise. Without
     * it, the answer is no.
     */
    public val onAsk: ((bot: String, title: String, summary: String, runId: Double) -> Awaitable<Boolean>)?

    /** Takes each line the bots say, prefixed by the bot's id. */
    public val onLine: ((line: String) -> Unit)?
}

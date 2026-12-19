import com.fenakhay.kwikibot.bot.BotStart as ClientBotStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/** What `botMain` hands to a bot. */
@JsExport
public class BotStart internal constructor(start: ClientBotStart) {

    /**
     * The wiki `kwikibot.toml` names, opened as its account. `botMain` closes it, so its `close` does
     * nothing.
     */
    public val wiki: Wiki = Wiki(start.wiki, CoroutineScope(SupervisorJob()), null)

    /** The common flags. */
    public val options: CommonOptions = CommonOptions(start.options)

    /** What the common flags did not take, in order, for the bot to read itself. */
    public val arguments: Array<String> = start.arguments.toTypedArray()

    /** The configuration the bot started from. */
    public val config: BotConfig = BotConfig(start.config)
}

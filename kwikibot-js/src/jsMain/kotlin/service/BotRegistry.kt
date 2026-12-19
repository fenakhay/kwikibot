import com.fenakhay.kwikibot.fleet.BotRegistry as ClientBotRegistry

/** The bots a fleet runs, by id. Throws when two of them have the same id. */
@JsExport
public class BotRegistry(bots: Array<BotSpec>) {
    private val registry = ClientBotRegistry(bots.map(::SpecBot))

    /** Every bot, in the order given. */
    public val all: Array<BotSpec>
        get() = registry.all.map { (it as SpecBot).spec }.toTypedArray()

    /** The bot called [id], or `null`. */
    public fun find(id: String): BotSpec? = (registry.find(id) as SpecBot?)?.spec

    /** The bot called [id], or a failure naming those there are. */
    public fun get(id: String): BotSpec = (registry.get(id) as SpecBot).spec
}

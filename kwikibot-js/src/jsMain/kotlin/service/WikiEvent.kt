import com.fenakhay.kwikibot.client.model.WikiEvent as ClientWikiEvent
import kotlin.js.Date

/** One change, as an event stream reports it. Every wiki is on a stream at once, so filter on [wiki]. */
@JsExport
public class WikiEvent internal constructor(private val event: ClientWikiEvent) {

    /** The database name of the wiki it happened on, such as `"enwiktionary"`. */
    public val wiki: String
        get() = event.wiki

    /**
     * `"edit"`, `"new"`, `"log"` or `"categorize"` on recent changes; what its stream calls it, or `""`, on
     * another.
     */
    public val type: EventType
        get() = event.type.unsafeCast<EventType>()

    /** The full title, with its namespace prefix. */
    public val title: String
        get() = event.title

    /** The namespace number. */
    public val namespace: Int
        get() = event.namespace

    /** Who made the change, or `null` where the stream withheld it. */
    public val user: String?
        get() = event.user

    /** The edit summary or log reason. */
    public val comment: String?
        get() = event.comment

    /** When it happened, as the stream reported it. */
    public val timestamp: Date?
        get() = event.timestamp?.let(::dateOf)

    /** The revision the change produced, or `null` on a log event. */
    public val revisionId: Double?
        get() = event.revisionId?.toDouble()

    /** The revision it was made from, or `null` on a page creation. */
    public val previousRevisionId: Double?
        get() = event.previousRevisionId?.toDouble()

    /** Whether it was flagged a bot's. */
    public val isBot: Boolean
        get() = event.isBot

    /** Whether the editor marked it minor. */
    public val isMinor: Boolean
        get() = event.isMinor

    /** Where in the stream this event was, to resume from. */
    public val offset: String?
        get() = event.offset

    /** Whether the event is from [wiki] and in one of [namespaces], any namespace when none are given. */
    public fun matches(wiki: String, namespaces: Array<Int>? = null): Boolean =
        event.matches(wiki, namespaces?.toSet().orEmpty())
}

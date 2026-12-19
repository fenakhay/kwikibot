import com.fenakhay.kwikibot.model.log.LogEvent as ClientLogEvent
import com.fenakhay.kwikibot.model.title.NamespaceMap
import kotlin.js.Date

/** One entry from a wiki log: a block, a move, a deletion, an upload. */
@JsExport
public class LogEvent
internal constructor(private val event: ClientLogEvent, private val namespaces: NamespaceMap) {

    /** The entry's own id, which orders the log and never repeats. */
    public val id: Double
        get() = event.id.toDouble()

    /** The log it belongs to, such as `"block"`, `"move"`, `"delete"`, `"upload"` or `"newusers"`. */
    public val type: String
        get() = event.type

    /** What was done, such as `"block"`, `"reblock"`, `"move_redir"`, `"revision"` or `"overwrite"`. */
    public val action: String
        get() = event.action

    /** The title of the page it is about, or `null` when that is hidden. */
    public val page: String?
        get() = event.page?.let { namespaces.format(it.title) }

    /** The wiki's own id for that page, or `null` when the wiki did not say. */
    public val pageId: Double?
        get() = event.page?.pageId?.value?.toDouble()?.takeIf { it != 0.0 }

    /** Who did it, or `null` when that is hidden. */
    public val user: String?
        get() = event.user

    /** When it was done. */
    public val timestamp: Date
        get() = dateOf(event.timestamp)

    /** The reason given, or `null` when that is hidden. */
    public val comment: String?
        get() = event.comment

    /** The change tags on it. */
    public val tags: Array<String>
        get() = event.tags.toTypedArray()

    /** The fields particular to this kind of entry. */
    public val details: LogDetails
        get() = LogDetails(event.details, namespaces)

    /** Whether any part of it is hidden. */
    public val isSuppressed: Boolean
        get() = event.isSuppressed
}

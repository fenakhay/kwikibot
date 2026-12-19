import com.fenakhay.kwikibot.model.log.RecentChange as ClientRecentChange
import com.fenakhay.kwikibot.model.title.NamespaceMap
import kotlin.js.Date

/** One entry from recent changes or a watchlist: an edit, a page creation or a log action. */
@JsExport
public class RecentChange
internal constructor(private val change: ClientRecentChange, private val namespaces: NamespaceMap) {

    /** The recent-changes id, which orders the stream. */
    public val id: Double
        get() = change.id.toDouble()

    /** `"edit"`, `"new"`, `"log"`, `"categorize"` or `"external"`. */
    public val type: ChangeType
        get() = change.type.unsafeCast<ChangeType>()

    /** The title of the page changed, or `null` when that is hidden. */
    public val page: String?
        get() = change.page?.let { namespaces.format(it.title) }

    /** The wiki's own id for that page, or `null` when the wiki did not say. */
    public val pageId: Double?
        get() = change.page?.pageId?.value?.toDouble()?.takeIf { it != 0.0 }

    /** Who changed it, or `null` when that is hidden. */
    public val user: String?
        get() = change.user

    /** When it happened. */
    public val timestamp: Date
        get() = dateOf(change.timestamp)

    /** The edit summary or log reason, or `null` when that is hidden. */
    public val comment: String?
        get() = change.comment

    /** The revision it produced, or `null` on a log entry. */
    public val revision: Double?
        get() = change.revisionId?.value?.toDouble()

    /** The revision it was made from, or `null` on a page creation and on a log entry. */
    public val previousRevision: Double?
        get() = change.previousRevisionId?.value?.toDouble()

    /** How many bytes the page gained, negative for a removal. */
    public val sizeChange: Int
        get() = change.sizeChange

    /** Whether the editor marked it minor. */
    public val minor: Boolean
        get() = change.isMinor

    /** Whether it was flagged a bot edit. */
    public val bot: Boolean
        get() = change.isBot

    /** Whether the edit created the page. */
    public val isNew: Boolean
        get() = change.isNew

    /**
     * Whether somebody has reviewed it, also `false` where that is not known, which [patrolled] tells apart.
     */
    public val isPatrolled: Boolean
        get() = change.isPatrolled

    /** The log entry, when this is a log action rather than an edit. */
    public val logEvent: LogEvent?
        get() = change.logEvent?.let { LogEvent(it, namespaces) }

    /** The change tags on it. */
    public val tags: Array<String>
        get() = change.tags.toTypedArray()

    /**
     * Whether somebody has reviewed it, or `null` where the wiki did not say: it tells only a session with
     * the `patrol` or `patrolmarks` right, on a wiki that patrols.
     */
    public val patrolled: Boolean?
        get() = change.patrolled

    /** Whether this is a log action rather than an edit. */
    public val isLogEntry: Boolean
        get() = change.isLogEntry
}

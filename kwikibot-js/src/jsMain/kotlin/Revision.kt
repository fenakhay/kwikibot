import com.fenakhay.kwikibot.model.page.Revision as ClientRevision
import kotlin.js.Date

/** One revision of a page. */
@JsExport
public class Revision internal constructor(private val revision: ClientRevision) {

    /** The revision's id. */
    public val id: Double
        get() = revision.id.value.toDouble()

    /** The revision before it, or `null` for a page's first. */
    public val parentId: Double?
        get() = revision.parentId?.value?.toDouble()

    /** When it was saved. */
    public val timestamp: Date
        get() = Date(revision.timestamp.toEpochMilliseconds().toDouble())

    /** Who saved it, or `null` when that is hidden. */
    public val user: String?
        get() = revision.user

    /** Its edit summary, or `null` when that is hidden. */
    public val comment: String?
        get() = revision.comment

    /** The page's size after it, in bytes. */
    public val size: Int
        get() = revision.size

    /** Whether it was marked minor. */
    public val minor: Boolean
        get() = revision.isMinor

    /** Whether it was marked as a bot's. */
    public val bot: Boolean
        get() = revision.isBot

    /** The change tags on it. */
    public val tags: Array<String>
        get() = revision.tags.toTypedArray()

    /** The hash of its content, which tells two revisions apart without reading them, or `null`. */
    public val sha1: String?
        get() = revision.sha1

    /** Whether who saved it is hidden. */
    public val isUserHidden: Boolean
        get() = revision.isUserHidden

    /** Whether its edit summary is hidden. */
    public val isCommentHidden: Boolean
        get() = revision.isCommentHidden
}

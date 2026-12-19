import com.fenakhay.kwikibot.client.model.Notification as ClientNotification
import kotlin.js.Date

/** One notification from Echo. */
@JsExport
public class Notification internal constructor(private val notification: ClientNotification) {

    /** Its own id. */
    public val id: Double
        get() = notification.id.toDouble()

    /** Its type, such as `"edit-user-talk"`, `"mention"` or `"reverted"`. */
    public val type: String
        get() = notification.type

    /** The page it is about, or `null`. */
    public val title: String?
        get() = notification.title

    /** Who caused it, or `null` when the wiki did not say. */
    public val agent: String?
        get() = notification.agent

    /** When it happened, or `null`. */
    public val timestamp: Date?
        get() = notification.timestamp?.let(::dateOf)

    /** Whether it has already been seen. */
    public val isRead: Boolean
        get() = notification.isRead
}

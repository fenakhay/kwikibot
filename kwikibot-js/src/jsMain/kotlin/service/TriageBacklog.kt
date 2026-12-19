import com.fenakhay.kwikibot.client.model.TriageBacklog as ClientTriageBacklog
import kotlin.js.Date

/** A queue in the new pages feed. */
@JsExport
public class TriageBacklog internal constructor(private val backlog: ClientTriageBacklog) {

    /** How many pages are in it. */
    public val count: Double
        get() = backlog.count.toDouble()

    /**
     * When the longest-waiting entered the queue or last changed review state, or `null` when it is empty.
     */
    public val oldest: Date?
        get() = backlog.oldest?.let(::dateOf)
}

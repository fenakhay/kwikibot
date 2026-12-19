import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.model.AbuseLogEntry as ClientAbuseLogEntry
import kotlin.js.Date

/** One action an abuse filter matched: what was asked for, and what this account may see. */
@JsExport
public class AbuseLogEntry
internal constructor(private val entry: ClientAbuseLogEntry, private val site: ClientWiki) {

    /** The entry's own number. */
    public val id: Double
        get() = entry.id.toDouble()

    /** The filter that matched, such as `"12"` or `"global-12"`, or `null`. */
    public val filterId: String?
        get() = entry.filterId

    /** The public description of that filter, or `null`. */
    public val filter: String?
        get() = entry.filter

    /** Who took the action, an account or an IP address, or `null`. */
    public val user: String?
        get() = entry.user

    /** The title of the page the action was on, or `null`. */
    public val page: String?
        get() = entry.page?.let(site::titleOf)

    /** What was attempted, such as `"edit"` or `"move"`, or `null`. */
    public val action: String?
        get() = entry.action

    /** What the filter did, such as `"warn"` or `"disallow"`, empty when it only logged. */
    public val result: Array<String>
        get() = entry.result.toTypedArray()

    /** When the action was attempted, or `null`. */
    public val timestamp: Date?
        get() = entry.timestamp?.let(::dateOf)

    /** The revision the action saved, or `null`. */
    public val revision: Double?
        get() = entry.revision?.value?.toDouble()

    /** Every variable the filter saw, by name, when `"details"` was asked for and may be seen, or `null`. */
    public val details: Record<String, JsonValue>?
        get() = entry.details?.let(::plainOf)

    /** Whether the entry has been hidden, when `"hidden"` was asked for, or `null`. */
    public val hidden: Boolean?
        get() = entry.hidden

    /** The database name of the wiki the action was on, which only a central wiki reports, or `null`. */
    public val wiki: String?
        get() = entry.wiki?.dbName
}

import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.model.AbuseFilter as ClientAbuseFilter
import kotlin.js.Date

/** One abuse filter: what was asked for, and what this account may see. */
@JsExport
public class AbuseFilter internal constructor(private val filter: ClientAbuseFilter) {

    /** The filter's number. */
    public val id: Double
        get() = filter.id.toDouble()

    /** The public description, or `null`. */
    public val description: String?
        get() = filter.description

    /** What it does when it matches, such as `"warn"` or `"disallow"`. */
    public val actions: Array<String>
        get() = filter.actions.toTypedArray()

    /** The rules it matches against, or `null`. */
    public val pattern: String?
        get() = filter.pattern

    /** Notes left by its editors, or `null`. */
    public val comments: String?
        get() = filter.comments

    /** How often it has matched, or `null`. */
    public val hits: Double?
        get() = filter.hits?.toDouble()

    /** Who last changed it, or `null`. */
    public val lastEditor: String?
        get() = filter.lastEditor

    /** When it was last changed, or `null`. */
    public val lastEdited: Date?
        get() = filter.lastEdited?.let(::dateOf)

    /** Its state, when `"flags"` was asked for. */
    public val flags: AbuseFilterFlags?
        get() = filter.flags?.let(::AbuseFilterFlags)

    /** The properties asked for that the wiki withheld from this account, as `properties` names them. */
    public val redacted: Array<AbuseFilterProperty>
        get() = filter.redacted.map { it.argumentName().unsafeCast<AbuseFilterProperty>() }.toTypedArray()
}

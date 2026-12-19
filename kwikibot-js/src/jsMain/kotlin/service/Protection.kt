import com.fenakhay.kwikibot.model.edit.Expiry
import com.fenakhay.kwikibot.model.edit.Protection as ClientProtection
import kotlin.js.Date

/** One restriction on a page: an action, who may still do it, and until when. */
@JsExport
public class Protection internal constructor(private val protection: ClientProtection) {

    /** The restricted action, such as `"edit"` or `"move"`. */
    public val action: String
        get() = protection.action

    /** The group that may still do it, such as `"sysop"` or `"autoconfirmed"`. */
    public val level: String
        get() = protection.level

    /** When the restriction lapses, or `null` if it does not. */
    public val expiry: Date?
        get() = (protection.expiry as? Expiry.At)?.let { dateOf(it.instant) }

    /** Whether it propagates to transcluded pages. */
    public val cascading: Boolean
        get() = protection.cascading

    /** Whether it is still in force at [now]. */
    public fun isActiveAt(now: Date): Boolean = protection.isActiveAt(instantOf(now))
}

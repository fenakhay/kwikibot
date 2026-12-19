import com.fenakhay.kwikibot.client.model.AbuseFilterFlags as ClientAbuseFilterFlags

/** The state of an abuse filter. */
@JsExport
public class AbuseFilterFlags internal constructor(private val flags: ClientAbuseFilterFlags) {

    /** Whether it checks edits at all. */
    public val isEnabled: Boolean
        get() = flags.isEnabled

    /** Whether it has been deleted, which leaves it listed but inert. */
    public val isDeleted: Boolean
        get() = flags.isDeleted

    /** Whether its rules are hidden from the public. */
    public val isPrivate: Boolean
        get() = flags.isPrivate

    /** Whether it reads protected variables, which hides its rules from more people still. */
    public val isProtected: Boolean
        get() = flags.isProtected

    /** Whether it is hidden even from administrators. Always `false` before MediaWiki 1.47. */
    public val isSuppressed: Boolean
        get() = flags.isSuppressed
}

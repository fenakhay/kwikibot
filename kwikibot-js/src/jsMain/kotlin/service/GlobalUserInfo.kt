import com.fenakhay.kwikibot.client.model.GlobalUserInfo as ClientGlobalUserInfo
import kotlin.js.Date

/** One account across a family of wikis, from CentralAuth. What was not asked for is empty, or `null`. */
@JsExport
public class GlobalUserInfo internal constructor(private val user: ClientGlobalUserInfo) {

    /** The account name. */
    public val name: String
        get() = user.name

    /** The global account's own id. */
    public val id: Double
        get() = user.id.toDouble()

    /** The database name of the wiki the account was made on, or `null` when CentralAuth does not know. */
    public val home: String?
        get() = user.home?.dbName

    /** When the global account was made, or `null`. */
    public val registration: Date?
        get() = user.registration?.let(::dateOf)

    /** Whether it is locked, so it can log in nowhere. */
    public val isLocked: Boolean
        get() = user.isLocked

    /** Whether it is hidden, which only a session that may see hidden accounts is told. */
    public val isHidden: Boolean
        get() = user.isHidden

    /** The global groups, when `"groups"` was asked for. */
    public val groups: Array<String>
        get() = user.groups.toTypedArray()

    /** What the global groups allow, when `"rights"` was asked for. */
    public val rights: Array<String>
        get() = user.rights.toTypedArray()

    /** The edits made on every wiki together, when `"edit-count"` was asked for. */
    public val editCount: Double?
        get() = user.editCount?.toDouble()

    /** The local accounts attached to it, when `"merged"` was asked for. */
    public val merged: Array<LocalAccount>
        get() = user.merged.map(::LocalAccount).toTypedArray()

    /** The local accounts of the same name not attached to it, when `"unattached"` was asked for. */
    public val unattached: Array<LocalAccount>
        get() = user.unattached.map(::LocalAccount).toTypedArray()
}

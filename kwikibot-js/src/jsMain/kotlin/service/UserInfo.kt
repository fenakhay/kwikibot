import com.fenakhay.kwikibot.model.user.UserInfo as ClientUserInfo
import kotlin.js.Date

/** What a wiki knows about one account, at the moment it was asked. */
@JsExport
public class UserInfo internal constructor(private val user: ClientUserInfo) {

    /** The account name, spelled as the wiki spells it. */
    public val name: String
        get() = user.name

    /** The account id, or `null` for an anonymous editor. */
    public val id: Double?
        get() = user.id?.toDouble()

    /** The groups the account is in. */
    public val groups: Array<String>
        get() = user.groups.toTypedArray()

    /** What the account may do. */
    public val rights: Array<String>
        get() = user.rights.toTypedArray()

    /** How many edits the account has made. */
    public val editCount: Double
        get() = user.editCount.toDouble()

    /** When the account was created, or `null` for one older than the wiki's records. */
    public val registration: Date?
        get() = user.registration?.let(::dateOf)

    /** The block in force, or `null` when there is none. */
    public val block: BlockInfo?
        get() = user.block?.let(::BlockInfo)

    /** Whether the name is an IP address rather than an account. */
    public val isAnonymous: Boolean
        get() = user.isAnonymous

    /**
     * Whether this is an account the wiki auto-created for a logged-out editor, who will most likely never
     * see a message left on it.
     */
    public val isTemporary: Boolean
        get() = user.isTemporary

    /** Whether there is no such account. */
    public val isMissing: Boolean
        get() = user.isMissing

    /** The grammatical gender the account chose, or `null`. */
    public val gender: String?
        get() = user.gender

    /** Whether this user can be sent email through the wiki. */
    public val emailable: Boolean
        get() = user.emailable

    /** Whether the account is blocked. */
    public val isBlocked: Boolean
        get() = user.isBlocked

    /** Whether the editor is a person's own account: not an address, a temporary account or a missing one. */
    public val isRegistered: Boolean
        get() = user.isRegistered

    /** Whether the user holds [right]. */
    public fun hasRight(right: String): Boolean = user.hasRight(right)

    /** Whether the user is in [group]. Prefer [hasRight]: groups are how rights are granted. */
    public fun inGroup(group: String): Boolean = user.inGroup(group)
}

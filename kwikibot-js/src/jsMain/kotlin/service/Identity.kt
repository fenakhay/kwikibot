import com.fenakhay.kwikibot.net.auth.Identity as ClientIdentity

/** The account a wiki sees, or an anonymous session. */
@JsExport
public class Identity internal constructor(private val identity: ClientIdentity) {

    /** The account name as the wiki spells it, or the address of an anonymous session. */
    public val name: String
        get() = identity.name

    /** The account's id, `0` for an anonymous session. */
    public val id: Double
        get() = identity.id.toDouble()

    /** The groups the account is in, sorted. */
    public val groups: Array<String>
        get() = identity.groups.sorted().toTypedArray()

    /** What the account may do, sorted. */
    public val rights: Array<String>
        get() = identity.rights.sorted().toTypedArray()

    /** Whether the wiki has flagged the account as a bot. */
    public val isBot: Boolean
        get() = identity.isBot

    /** Whether the session is anonymous. */
    public val isAnonymous: Boolean
        get() = identity.isAnonymous

    /** How many titles, page ids, revision ids or usernames one query may name for this account. */
    public val batchLimit: Int
        get() = identity.batchLimit

    /** Whether the account holds [right]. */
    public fun has(right: String): Boolean = right in identity
}

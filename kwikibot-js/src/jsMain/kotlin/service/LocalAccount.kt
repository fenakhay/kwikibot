import com.fenakhay.kwikibot.client.model.LocalAccount as ClientLocalAccount
import kotlin.js.Date

/** An account on one wiki, as a `GlobalUserInfo` lists them. */
@JsExport
public class LocalAccount internal constructor(private val account: ClientLocalAccount) {

    /** The wiki, by database name. */
    public val wiki: String
        get() = account.wiki.dbName

    /** How many edits it has made there. */
    public val editCount: Double
        get() = account.editCount.toDouble()

    /** When it was made there, or `null`. */
    public val registration: Date?
        get() = account.registration?.let(::dateOf)

    /** The groups it is in there. */
    public val groups: Array<String>
        get() = account.groups.toTypedArray()

    /** The block on it there, or `null`. */
    public val block: BlockInfo?
        get() = account.block?.let(::BlockInfo)

    /** The wiki's address, for an attached account. */
    public val url: String?
        get() = account.url

    /** Its id on that wiki, for an attached account. */
    public val id: Double?
        get() = account.id?.toDouble()

    /** When it was attached to the global account, for an attached account. */
    public val attached: Date?
        get() = account.attached?.let(::dateOf)

    /** How it came to be attached, such as `"login"` or `"password"`, for an attached account. */
    public val attachMethod: String?
        get() = account.attachMethod
}

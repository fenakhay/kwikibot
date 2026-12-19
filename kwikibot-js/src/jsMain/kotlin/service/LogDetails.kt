import com.fenakhay.kwikibot.model.log.LogDetails as ClientLogDetails
import com.fenakhay.kwikibot.model.title.NamespaceMap
import kotlin.js.Date

/**
 * The part of a log entry that depends on what kind of entry it is. [kind] says which, and only the fields it
 * names are set: the others are `null`.
 */
@JsExport
public class LogDetails
internal constructor(private val details: ClientLogDetails, private val namespaces: NamespaceMap) {

    /**
     * `"none"` for an entry with no fields of its own; `"move"`, with [target] and [suppressedRedirect];
     * `"block"`, with [duration], [expiry], [flags], [isPartial] and [isInfinite]; `"upload"`, with [sha1];
     * `"protect"`, with [protections] and [description]; `"rights"`, with [added] and [removed]; `"patrol"`,
     * with [revision], [previous] and [automatic]; `"unknown"` for a log this library does not model, with
     * [fields].
     */
    public val kind: LogDetailsKind
        get() =
            when (details) {
                ClientLogDetails.None -> "none"
                is ClientLogDetails.Move -> "move"
                is ClientLogDetails.Block -> "block"
                is ClientLogDetails.Upload -> "upload"
                is ClientLogDetails.Protect -> "protect"
                is ClientLogDetails.Rights -> "rights"
                is ClientLogDetails.Patrol -> "patrol"
                is ClientLogDetails.Unknown -> "unknown"
            }.unsafeCast<LogDetailsKind>()

    /** Where a moved page went. */
    public val target: String?
        get() = (details as? ClientLogDetails.Move)?.let { namespaces.format(it.target) }

    /** Whether the mover suppressed the redirect a move normally leaves behind. */
    public val suppressedRedirect: Boolean?
        get() = (details as? ClientLogDetails.Move)?.suppressedRedirect

    /** A block's duration as entered, such as `"1 week"`, or `null` on an unblock. */
    public val duration: String?
        get() = (details as? ClientLogDetails.Block)?.duration

    /** When a block ends, or `null` if it never does, and on an unblock. */
    public val expiry: Date?
        get() = (details as? ClientLogDetails.Block)?.expiry?.let(::dateOf)

    /** A block's flags, such as `"nocreate"`, `"noemail"` or `"autoblock"`. */
    public val flags: Array<String>?
        get() = (details as? ClientLogDetails.Block)?.flags?.toTypedArray()

    /** Whether a block covers only some pages or actions rather than the whole wiki. */
    public val isPartial: Boolean?
        get() = (details as? ClientLogDetails.Block)?.isPartial

    /** Whether a block never expires, which an unblock also says: read the entry's action first. */
    public val isInfinite: Boolean?
        get() = (details as? ClientLogDetails.Block)?.isInfinite

    /** The hash of an uploaded file. */
    public val sha1: String?
        get() = (details as? ClientLogDetails.Upload)?.sha1

    /** The restrictions a change of protection set. */
    public val protections: Array<Protection>?
        get() = (details as? ClientLogDetails.Protect)?.protections?.map(::Protection)?.toTypedArray()

    /** The wiki's own summary of a change of protection, meant for a reader. */
    public val description: String?
        get() = (details as? ClientLogDetails.Protect)?.description

    /** The groups a user gained. */
    public val added: Array<String>?
        get() = (details as? ClientLogDetails.Rights)?.added?.toTypedArray()

    /** The groups a user lost. */
    public val removed: Array<String>?
        get() = (details as? ClientLogDetails.Rights)?.removed?.toTypedArray()

    /** The revision marked patrolled. */
    public val revision: Double?
        get() = (details as? ClientLogDetails.Patrol)?.revision?.value?.toDouble()?.takeIf { it != 0.0 }

    /** The revision patrolled before it, when the log records one. */
    public val previous: Double?
        get() = (details as? ClientLogDetails.Patrol)?.previous?.value?.toDouble()

    /** Whether the wiki patrolled it by itself. */
    public val automatic: Boolean?
        get() = (details as? ClientLogDetails.Patrol)?.automatic

    /** An unmodelled entry's own scalar fields under the API's names, as strings. */
    public val fields: Record<String, String>?
        get() = (details as? ClientLogDetails.Unknown)?.fields?.toRecord { it }
}

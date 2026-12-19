import com.fenakhay.kwikibot.model.user.BlockInfo as ClientBlockInfo
import kotlin.js.Date

/** A block in force. */
@JsExport
public class BlockInfo internal constructor(private val block: ClientBlockInfo) {

    /** The block's own id, or `null` when the wiki did not say. */
    public val id: Double?
        get() = block.id?.toDouble()

    /** Who imposed it, or `null` when the wiki did not say. */
    public val by: String?
        get() = block.by

    /** The reason given, or `null` when the wiki did not say. */
    public val reason: String?
        get() = block.reason

    /** When it started, or `null` when the wiki did not say. */
    public val since: Date?
        get() = block.since?.let(::dateOf)

    /** When it ends, or `null` if it does not. */
    public val expiry: Date?
        get() = block.expiry?.let(::dateOf)

    /** Whether it covers only some pages or actions rather than the whole wiki. */
    public val isPartial: Boolean
        get() = block.isPartial

    /** Whether it never expires. */
    public val isInfinite: Boolean
        get() = block.isInfinite
}

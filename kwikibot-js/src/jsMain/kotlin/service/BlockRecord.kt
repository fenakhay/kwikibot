import com.fenakhay.kwikibot.model.user.BlockRecord as ClientBlockRecord

/** One entry in a wiki's block list, which names what is blocked. */
@JsExport
public class BlockRecord internal constructor(private val record: ClientBlockRecord) {

    /** The block itself. */
    public val info: BlockInfo
        get() = BlockInfo(record.info)

    /** The account, address or range blocked, or `null` when that is hidden. */
    public val target: String?
        get() = record.target

    /** Whether the wiki applied this itself, following an address used by a blocked account. */
    public val isAutomatic: Boolean
        get() = record.isAutomatic

    /** Whether the target is an address range. */
    public val isRange: Boolean
        get() = record.isRange
}

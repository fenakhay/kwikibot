import com.fenakhay.kwikibot.client.model.FlaggedInfo as ClientFlaggedInfo
import kotlin.js.Date

/** What a wiki running FlaggedRevs says about a page's reviewed state. */
@JsExport
public class FlaggedInfo
internal constructor(
    /** The page. */
    public val title: String,
    private val info: ClientFlaggedInfo,
) {
    /** The revision readers are shown, which lags the newest while changes are pending. */
    public val stableRevisionId: Double
        get() = info.stableRevisionId.toDouble()

    /** The review level, as the wiki configures them. */
    public val level: Int
        get() = info.level

    /** The level as the wiki names it, such as `"stable"`, or `null`. */
    public val levelText: String?
        get() = info.levelText

    /** When the oldest unreviewed edit was made, or `null` when nothing is pending. */
    public val pendingSince: Date?
        get() = info.pendingSince?.let(::dateOf)

    /** Whether edits are waiting for review, so that the newest revision is not the one shown. */
    public val hasPendingChanges: Boolean
        get() = info.hasPendingChanges
}

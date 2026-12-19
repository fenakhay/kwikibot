import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.service.EditBuilder
import com.fenakhay.kwikibot.model.page.PageRef

/** One edit a `FakePageService` applied, with everything the bot said of it. */
@JsExport
public class FakeEdit internal constructor(ref: PageRef, private val edit: EditBuilder) {

    /** The page edited, prefix included in English. */
    public val title: String = nameOf(ref)

    /** The new text, or `null` for an edit that only added some. */
    public val text: String?
        get() = edit.text

    /** The edit summary. */
    public val summary: String
        get() = edit.summary

    /** The text put before the page's. */
    public val prependText: String?
        get() = edit.prependText

    /** The text put after the page's. */
    public val appendText: String?
        get() = edit.appendText

    /** Whether it was marked minor. */
    public val minor: Boolean
        get() = edit.minor

    /** Whether it was marked as a bot's. */
    public val bot: Boolean
        get() = edit.bot

    /** The change tags on it. */
    public val tags: Array<String>
        get() = edit.tags.toTypedArray()

    /** The section it replaces, or `"new"`, or `null` for the whole page. */
    public val section: String?
        get() = edit.section

    /** The heading of a new section. */
    public val sectionTitle: String?
        get() = edit.sectionTitle

    /** The revision the text was computed from. */
    public val baseRevision: Double?
        get() = edit.baseRevision?.value?.toDouble()

    /** Whether the page had to not exist yet. */
    public val createOnly: Boolean
        get() = edit.createOnly

    /** Whether the page had to exist already. */
    public val noCreate: Boolean
        get() = edit.noCreate

    /** What it does to the watchlist, as `EditOptions` spells it. */
    public val watchlist: WatchMode
        get() = edit.watchlist.argumentName().unsafeCast<WatchMode>()

    /** How long the page is watched for. */
    public val watchlistExpiry: String?
        get() = edit.watchlistExpiry
}

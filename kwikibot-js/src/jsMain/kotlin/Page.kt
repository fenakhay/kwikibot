import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.title.NamespaceMap
import kotlin.js.Date

/** A page's current text and the revision it is. */
@JsExport
public class Page
internal constructor(private val content: PageContent, private val namespaces: NamespaceMap) {

    /** The page's title, prefix included. */
    public val title: String
        get() = namespaces.format(content.ref.title)

    /** The text. */
    public val text: String
        get() = content.text

    /** The revision this text is, to pass back to `edit` as its base revision. */
    public val revision: Double
        get() = content.revisionId.value.toDouble()

    /** When the revision was saved, or `null` when the wiki did not say. */
    public val timestamp: Date?
        get() = content.timestamp?.let { Date(it.toEpochMilliseconds().toDouble()) }

    /** Who saved the revision, or `null` when the wiki did not say or revision deletion hid it. */
    public val user: String?
        get() = content.user

    /** Whether the page is a redirect. */
    public val isRedirect: Boolean
        get() = content.isRedirect

    /** Where the page redirects, which may be on another wiki, or `null` when it is not a redirect. */
    public val redirectTarget: String?
        get() = content.redirectTarget?.let { Title(it, namespaces).toString() }

    /** What kind of content the text is, such as `"wikitext"`, `"json"` or `"Scribunto"`. */
    public val contentModel: String
        get() = content.contentModel.id

    /** The wiki's own id for the page, or `null` when the wiki did not say. */
    public val pageId: Double?
        get() = content.ref.pageId?.value?.toDouble()

    /** The text, parsed. */
    public fun wikitext(): Wikitext = parse(content.text)
}

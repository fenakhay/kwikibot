import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.model.TriagePage as ClientTriagePage
import kotlin.js.Date

/** One page in the new pages feed. */
@JsExport
public class TriagePage
internal constructor(private val page: ClientTriagePage, private val wiki: ClientWiki) {

    /** The page's title. */
    public val title: String
        get() = wiki.titleOf(page.page)

    /** When it was created, or `null`. */
    public val created: Date?
        get() = page.created?.let(::dateOf)

    /** Who created it, or `null` when the account has been hidden. */
    public val creator: String?
        get() = page.creator

    /** Whether the creator is a temporary account. */
    public val creatorIsTemporary: Boolean
        get() = page.creatorIsTemporary

    /**
     * How far it has got through review: `"unreviewed"`, `"reviewed"`, `"patrolled"` or `"autopatrolled"`, or
     * `null` for a state this library does not know.
     */
    public val status: TriageStatus?
        get() = page.status?.argumentName().unsafeCast<TriageStatus?>()

    /** Who last reviewed it, or `null` when nobody has or the reviewer has been hidden. */
    public val reviewer: String?
        get() = page.reviewer

    /** When its review state last changed, or `null`. */
    public val reviewUpdated: Date?
        get() = page.reviewUpdated?.let(::dateOf)

    /** Whether it is a redirect. */
    public val isRedirect: Boolean
        get() = page.isRedirect

    /** Whether nothing links to it, as PageTriage last counted. */
    public val isOrphan: Boolean
        get() = page.isOrphan
}

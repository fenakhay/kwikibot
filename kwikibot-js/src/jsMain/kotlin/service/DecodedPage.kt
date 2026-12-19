import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.protocol.decode.PageResult

/** One entry of a `query` result's `pages`. */
@JsExport
public class DecodedPage internal constructor(private val result: PageResult, private val wiki: ClientWiki) {

    /** `"existing"`, `"missing"`, or `"invalid"` for a title the wiki refused. */
    public val kind: DecodedPageKind
        get() =
            when (result) {
                is PageResult.Existing -> "existing"
                is PageResult.Missing -> "missing"
                is PageResult.Invalid -> "invalid"
            }.unsafeCast<DecodedPageKind>()

    /** The page's title, or on an `"invalid"`, the title as it was sent. */
    public val title: String
        get() =
            when (result) {
                is PageResult.Existing -> wiki.titleOf(result.ref)
                is PageResult.Missing -> wiki.titleOf(result.ref)
                is PageResult.Invalid -> result.raw
            }

    /** On an `"invalid"`, why the wiki refused it. */
    public val reason: String?
        get() = (result as? PageResult.Invalid)?.reason

    /** On an `"existing"`, what kind of content it holds. */
    public val contentModel: String?
        get() = (result as? PageResult.Existing)?.contentModel?.id

    /** On an `"existing"`, whether it redirects elsewhere. */
    public val isRedirect: Boolean?
        get() = (result as? PageResult.Existing)?.isRedirect

    /** On an `"existing"`, its newest revision, when the query asked for revisions. */
    public val latestRevision: Revision?
        get() = (result as? PageResult.Existing)?.latestRevision?.let(::Revision)

    /** On an `"existing"`, its text, when the query asked for content. */
    public val content: Page?
        get() = (result as? PageResult.Existing)?.content?.let { Page(it, wiki.namespaces) }
}

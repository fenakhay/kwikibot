import com.fenakhay.kwikibot.bot.source.redirects
import com.fenakhay.kwikibot.bot.source.textMatching
import com.fenakhay.kwikibot.bot.source.textNotMatching
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.model.page.PageContent
import kotlin.js.RegExp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

/** Pages with their text. Each narrowing makes a new stream and leaves this one as it was. */
@JsExport
public class PageContents
internal constructor(
    private val contents: Flow<PageContent>,
    private val wiki: ClientWiki,
    private val scope: CoroutineScope,
) {

    /** The pages, fetched as the walk asks. */
    public fun pages(): AsyncIterable<Page> = contents.toAsyncIterable(scope) { Page(it, wiki.namespaces) }

    /** Only pages whose text matches [pattern]. */
    public fun textMatching(pattern: RegExp): PageContents =
        PageContents(contents.textMatching(pattern.toRegex()), wiki, scope)

    /** Only pages whose text does not match [pattern]. */
    public fun textNotMatching(pattern: RegExp): PageContents =
        PageContents(contents.textNotMatching(pattern.toRegex()), wiki, scope)

    /** Only pages that are redirects, or with [keep] `false`, only pages that are not. */
    public fun redirects(keep: Boolean = true): PageContents =
        PageContents(contents.redirects(keep), wiki, scope)
}

import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.model.LintError as ClientLintError

/** One problem the Linter extension found on a page. */
@JsExport
public class LintError
internal constructor(private val error: ClientLintError, private val wiki: ClientWiki) {

    /** The error's own id, stable while the problem is still on the page. */
    public val id: Double
        get() = error.id.toDouble()

    /** Its category, such as `"obsolete-tag"` or `"missing-end-tag"`. */
    public val category: String
        get() = error.category

    /** The page it was found on, or `null`. */
    public val page: String?
        get() = error.page?.let(wiki::titleOf)

    /** Where in the wikitext it starts, as a byte offset, or `null`. */
    public val rangeStart: Int?
        get() = error.range?.first

    /** Where in the wikitext it ends, as a byte offset, or `null`. */
    public val rangeEnd: Int?
        get() = error.range?.last

    /** Whatever else Linter recorded about it, which varies by category. */
    public val details: Record<String, String>
        get() = error.details.toRecord { it }
}

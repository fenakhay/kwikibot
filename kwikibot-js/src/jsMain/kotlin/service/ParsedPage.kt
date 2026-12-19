import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.model.render.ParsedPage as ClientParsedPage

/** What a page or a draft turns into once the wiki has parsed it: what was asked for, the rest empty. */
@JsExport
public class ParsedPage
internal constructor(private val page: ClientParsedPage, private val wiki: ClientWiki) {

    /** The rendered HTML, when it was asked for. */
    public val html: String?
        get() = page.html

    /** The headings, each carrying the `index` an edit takes. */
    public val sections: Array<RenderedSection>
        get() = page.sections.map(::RenderedSection).toTypedArray()

    /** Every page the text links to, red links included. */
    public val links: Array<ResolvedLink>
        get() = page.links.map { ResolvedLink(it, wiki) }.toTypedArray()

    /** Every template it transcludes, after expansion rather than as written. */
    public val templates: Array<ResolvedLink>
        get() = page.templates.map { ResolvedLink(it, wiki) }.toTypedArray()

    /** The titles of the categories it files itself under, in the order the wiki lists them. */
    public val categories: Array<String>
        get() = page.categories.map(wiki::titleOf).toTypedArray()

    /** The titles of the files it uses. */
    public val images: Array<String>
        get() = page.images.map(wiki::titleOf).toTypedArray()

    /** The external URLs it links to. */
    public val externalLinks: Array<String>
        get() = page.externalLinks.toTypedArray()

    /** The revision parsed, or `null` when unsaved wikitext was. */
    public val revision: Double?
        get() = page.revision?.value?.toDouble()

    /** How much of each parser limit the parse used, when that was asked for. */
    public val limitReport: LimitReport?
        get() = page.limitReport?.let(::LimitReport)
}

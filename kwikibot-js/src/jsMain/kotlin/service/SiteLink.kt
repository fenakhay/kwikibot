import com.fenakhay.kwikibot.model.page.SiteLink as ClientSiteLink

/** A link to a page on another wiki, such as `[[fr:Volcan]]`, to build rather than to parse. */
@JsExport
public class SiteLink(
    /** The interwiki prefix, such as `"fr"`, `"w"` or `"commons"`. */
    public val prefix: String,
    /** The title on that wiki, with its own namespace prefix when it has one. */
    public val title: String,
    /** The text to show, or `null` to show the target. */
    public val text: String? = null,
) {
    private val link = ClientSiteLink(prefix, title, text)

    /**
     * The wikitext of this link. [forced] writes the leading colon that makes it a link in the sentence
     * rather than an interlanguage link filed at the bottom of the page.
     */
    public fun render(forced: Boolean = false): String = link.render(forced)

    /** The wikitext of this link, unforced. */
    override fun toString(): String = link.toString()
}

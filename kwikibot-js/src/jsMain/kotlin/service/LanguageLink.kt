import com.fenakhay.kwikibot.model.page.LanguageLink as ClientLanguageLink

/**
 * A link from a page to the same subject on another language's wiki. The title is that wiki's, which may
 * differ from this one's.
 */
@JsExport
public class LanguageLink internal constructor(private val link: ClientLanguageLink) {

    /** The language code, as the wiki's interwiki map spells it. */
    public val code: String
        get() = link.code.code

    /** The title on the other wiki. */
    public val title: String
        get() = link.title

    /** The full URL, or `null` when the wiki did not say. */
    public val url: String?
        get() = link.url

    /** The language's name in its own language, or `null` when the wiki did not say. */
    public val autonym: String?
        get() = link.autonym

    /** The language's name in the wiki's content language, or `null` when the wiki did not say. */
    public val name: String?
        get() = link.name
}

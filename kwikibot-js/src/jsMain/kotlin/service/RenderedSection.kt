import com.fenakhay.kwikibot.model.render.RenderedSection as ClientRenderedSection

/** One heading of a page, as the wiki renders it. */
@JsExport
public class RenderedSection internal constructor(private val section: ClientRenderedSection) {

    /** What an edit takes as its `section`. A string: the wiki numbers some subsections `T-1`. */
    public val index: String
        get() = section.index

    /** The heading text, with markup already resolved. */
    public val heading: String
        get() = section.heading

    /** The heading level, `2` for a second-level heading. */
    public val level: Int
        get() = section.level

    /** Depth in the contents list, which starts at 1 whatever the heading level is. */
    public val tocLevel: Int
        get() = section.tocLevel

    /** The section number as the contents list shows it, such as `"1.2"`. */
    public val number: String
        get() = section.number

    /** The fragment that links to this section. */
    public val anchor: String
        get() = section.anchor

    /** Where the section starts in the wikitext, or `null` for one a template produced. */
    public val byteOffset: Int?
        get() = section.byteOffset
}

import com.fenakhay.kwikibot.model.page.render
import com.fenakhay.kwikibot.model.page.renderPiped
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title as ParsedTitle

/** A page title, read the way MediaWiki reads one. */
@JsExport
public class Title
internal constructor(internal val title: ParsedTitle, private val namespaces: NamespaceMap) {

    /**
     * `"local"` for a page of this wiki, `"interwiki"` for one on another, `"invalid"` for no page at all.
     */
    public val kind: TitleKind
        get() =
            when (title) {
                is ParsedTitle.Local -> "local"
                is ParsedTitle.Interwiki -> "interwiki"
                is ParsedTitle.Invalid -> "invalid"
            }.unsafeCast<TitleKind>()

    /** The namespace number, or `null` unless the title is local. */
    public val namespace: Int?
        get() = (title as? ParsedTitle.Local)?.namespace?.id

    /** The title without its namespace prefix, normalised, or `null` unless it is local. */
    public val text: String?
        get() = (title as? ParsedTitle.Local)?.text

    /** The interwiki prefix, or `null` unless the title is an interwiki one. */
    public val interwiki: String?
        get() = (title as? ParsedTitle.Interwiki)?.prefix

    /** What follows `#`, or `null`. */
    public val fragment: String?
        get() = title.fragment

    /** Why the title is invalid, such as `"illegal-character"`, or `null` when it is valid. */
    public val invalidReason: TitleProblem?
        get() =
            (title as? ParsedTitle.Invalid)
                ?.reason
                ?.name
                ?.lowercase()
                ?.replace('_', '-')
                .unsafeCast<TitleProblem?>()

    /** The text after an interwiki prefix, which is the other wiki's title, or `null` unless interwiki. */
    public val rest: String?
        get() = (title as? ParsedTitle.Interwiki)?.rest

    /** The text as it was given, before any normalising, or `null` unless the title is invalid. */
    public val raw: String?
        get() = (title as? ParsedTitle.Invalid)?.raw

    /**
     * The wikitext of a link to this page, showing [text] when one is given, or `null` unless it is local.
     * [forced] writes the leading colon a category or file needs to be linked to rather than used.
     */
    public fun render(text: String? = null, forced: Boolean = false): String? =
        (title as? ParsedTitle.Local)?.render(namespaces, text, forced)

    /**
     * The wikitext of a link showing only the part of the title before a comma or bracket, as the pipe trick
     * does, or `null` unless it is local.
     */
    public fun renderPiped(): String? = (title as? ParsedTitle.Local)?.renderPiped(namespaces)

    /**
     * The title in full, its fragment included: namespace prefix and text, or the interwiki prefix and the
     * rest, or as given when it is invalid.
     */
    override fun toString(): String =
        when (title) {
            is ParsedTitle.Local -> namespaces.format(title)
            is ParsedTitle.Interwiki -> "${title.prefix}:${title.rest}"
            is ParsedTitle.Invalid -> title.raw
        }
}

import com.fenakhay.kwikibot.wikitext.node.ExternalLink as ParsedExternalLink

/** A link off the wiki, `[url title]`, or a bare URL in running text. */
@JsExport
public class ExternalLink internal constructor(internal val link: ParsedExternalLink) {

    /** The URL, which may hold a template its expansion completes. */
    public val url: Wikitext
        get() = Wikitext(link.url)

    /** The label after the URL, or `null`. */
    public val title: Wikitext?
        get() = link.title?.let(::Wikitext)

    /** Whether it was bracketed. A bare URL in running text was not. */
    public val brackets: Boolean
        get() = link.brackets

    /** What is written between the URL and a label, `" "` when there is none to separate. */
    public val separator: String
        get() = link.separator

    /** This link as a node. */
    public val node: Node
        get() = Node(link)

    /** This link as wikitext. */
    override fun toString(): String = link.serialize()
}

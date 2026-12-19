import com.fenakhay.kwikibot.wikitext.node.WikiLink as ParsedLink

/** A link to another page of the wiki, `[[target|text]]`. */
@JsExport
public class Link internal constructor(internal val link: ParsedLink) {

    /** The page linked to, as plain text. */
    public val target: String
        get() = link.title

    /** What is shown in place of the target when the link is piped, as visible text, or `null`. */
    public val text: String?
        get() = link.text?.text

    /** The page linked to, as wikitext. */
    public val targetMarkup: Wikitext
        get() = Wikitext(link.target)

    /** What is shown in place of the target, as wikitext, or `null`. */
    public val textMarkup: Wikitext?
        get() = link.text?.let(::Wikitext)

    /** This link as a node, to give to `Wikitext.replace` and the like. */
    public val node: Node
        get() = Node(link)

    /** The link as wikitext. */
    override fun toString(): String = link.serialize()
}

import com.fenakhay.kwikibot.wikitext.node.Tag as ParsedTag

/** A tag: `<ref>...</ref>`, `<br />`, or the wiki markup that stands in for one. */
@JsExport
public class Tag internal constructor(internal val tag: ParsedTag) {

    /** The tag's name as written; MediaWiki compares it ignoring case. */
    public val name: String
        get() = tag.name

    /** What sits between the opening and closing tags, or `null`. */
    public val contents: Wikitext?
        get() = tag.contents?.let(::Wikitext)

    /** Its attributes, in the order written. */
    public val attributes: Array<Attribute>
        get() = tag.attributes.map(::Attribute).toTypedArray()

    /** Whether it was written as `<br />` rather than as a pair. */
    public val selfClosing: Boolean
        get() = tag.selfClosing

    /** The markup that made the tag when it was not written as HTML: `'''` for bold, `*` for a list item. */
    public val wikiMarkup: String?
        get() = tag.wikiMarkup

    /** The whitespace before the closing `>`. */
    public val padding: String
        get() = tag.padding

    /** Whether the closing tag was absent: a `<br>`, or an opening tag MediaWiki ends somewhere else. */
    public val implicitClose: Boolean
        get() = tag.implicitClose

    /** The closing tag as written when it differs from `</name>`, or `null`. */
    public val closing: String?
        get() = tag.closing

    /** Whether [contents] is the body as written rather than parsed, as in `<nowiki>` or `<pre>`. */
    public val verbatim: Boolean
        get() = tag.verbatim

    /** This tag as a node. */
    public val node: Node
        get() = Node(tag)

    /** This tag as wikitext. */
    override fun toString(): String = tag.serialize()
}

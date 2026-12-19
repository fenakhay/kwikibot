import com.fenakhay.kwikibot.wikitext.node.Argument as ParsedArgument
import com.fenakhay.kwikibot.wikitext.node.Comment as ParsedComment
import com.fenakhay.kwikibot.wikitext.node.ExternalLink as ParsedExternalLink
import com.fenakhay.kwikibot.wikitext.node.Heading as ParsedHeading
import com.fenakhay.kwikibot.wikitext.node.HtmlEntity as ParsedHtmlEntity
import com.fenakhay.kwikibot.wikitext.node.Node as ParsedNode
import com.fenakhay.kwikibot.wikitext.node.Tag as ParsedTag
import com.fenakhay.kwikibot.wikitext.node.Template as ParsedTemplate
import com.fenakhay.kwikibot.wikitext.node.TextNode
import com.fenakhay.kwikibot.wikitext.node.WikiLink as ParsedLink

/**
 * One piece of parsed wikitext. [kind] says which it is, and so which field is set; every node writes itself
 * back exactly as it was read.
 */
@JsExport
public class Node internal constructor(internal val node: ParsedNode) {

    /**
     * `"text"`, `"comment"`, `"template"`, `"argument"`, `"wiki-link"`, `"external-link"`, `"heading"`,
     * `"html-entity"` or `"tag"`.
     */
    public val kind: NodeKind
        get() =
            when (node) {
                is TextNode -> "text"
                is ParsedComment -> "comment"
                is ParsedTemplate -> "template"
                is ParsedArgument -> "argument"
                is ParsedLink -> "wiki-link"
                is ParsedExternalLink -> "external-link"
                is ParsedHeading -> "heading"
                is ParsedHtmlEntity -> "html-entity"
                is ParsedTag -> "tag"
            }.unsafeCast<NodeKind>()

    /** A `"text"`'s text. */
    public val text: String?
        get() = (node as? TextNode)?.text

    /** A `"comment"`. */
    public val comment: Comment?
        get() = (node as? ParsedComment)?.let(::Comment)

    /** A `"template"`. */
    public val template: Template?
        get() = (node as? ParsedTemplate)?.let(::Template)

    /** An `"argument"`. */
    public val argument: Argument?
        get() = (node as? ParsedArgument)?.let(::Argument)

    /** A `"wiki-link"`. */
    public val link: Link?
        get() = (node as? ParsedLink)?.let(::Link)

    /** An `"external-link"`. */
    public val externalLink: ExternalLink?
        get() = (node as? ParsedExternalLink)?.let(::ExternalLink)

    /** A `"heading"`. */
    public val heading: Heading?
        get() = (node as? ParsedHeading)?.let(::Heading)

    /** An `"html-entity"`. */
    public val htmlEntity: HtmlEntity?
        get() = (node as? ParsedHtmlEntity)?.let(::HtmlEntity)

    /** A `"tag"`. */
    public val tag: Tag?
        get() = (node as? ParsedTag)?.let(::Tag)

    /** This node as wikitext. */
    override fun toString(): String = node.serialize()
}

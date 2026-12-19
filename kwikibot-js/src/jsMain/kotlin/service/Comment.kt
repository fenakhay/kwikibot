import com.fenakhay.kwikibot.wikitext.node.Comment as ParsedComment

/** A comment, `<!-- ... -->`. */
@JsExport
public class Comment internal constructor(internal val comment: ParsedComment) {

    /** What sits between the markers. */
    public val contents: String
        get() = comment.contents

    /** Whether it ends with `-->`. One that does not runs to the end of the page. */
    public val closed: Boolean
        get() = comment.closed

    /** This comment as a node. */
    public val node: Node
        get() = Node(comment)

    /** This comment as wikitext. */
    override fun toString(): String = comment.serialize()
}

import com.fenakhay.kwikibot.wikitext.node.Heading as ParsedHeading

/** A heading, `== Heading ==`. */
@JsExport
public class Heading internal constructor(internal val heading: ParsedHeading) {

    /** The text between the equals signs. */
    public val title: Wikitext
        get() = Wikitext(heading.title)

    /** How many equals signs are on each side: 2 for a top-level section. */
    public val level: Int
        get() = heading.level

    /** This heading as a node. */
    public val node: Node
        get() = Node(heading)

    /** This heading as wikitext. */
    override fun toString(): String = heading.serialize()
}

import com.fenakhay.kwikibot.wikitext.node.HtmlEntity as ParsedHtmlEntity

/** An entity, `&amp;`, `&#65;` or `&#x41;`. */
@JsExport
public class HtmlEntity internal constructor(internal val entity: ParsedHtmlEntity) {

    /** The entity's body: a name, or the digits of a numeric one. */
    public val value: String
        get() = entity.value

    /** Whether it was written as a number rather than as a name. */
    public val numeric: Boolean
        get() = entity.numeric

    /** The `x` or `X` as written in a hexadecimal one, or `null`. */
    public val hexChar: HexMarker?
        get() = entity.hexChar.unsafeCast<HexMarker?>()

    /** This entity as a node. */
    public val node: Node
        get() = Node(entity)

    /** This entity as wikitext. */
    override fun toString(): String = entity.serialize()
}

import com.fenakhay.kwikibot.wikitext.node.Attribute as ParsedAttribute

/** One attribute of a tag, with the whitespace that surrounded it. */
@JsExport
public class Attribute internal constructor(internal val attribute: ParsedAttribute) {

    /** The attribute's name as written. */
    public val name: Wikitext
        get() = Wikitext(attribute.name)

    /** Its value, or `null` for a bare attribute such as `nowrap`. */
    public val value: Wikitext?
        get() = attribute.value?.let(::Wikitext)

    /** The quote character used, or `null` where the value was unquoted. */
    public val quote: QuoteMark?
        get() = attribute.quote.unsafeCast<QuoteMark?>()

    /** The whitespace before the name. */
    public val padFirst: String
        get() = attribute.padFirst

    /** The whitespace before the equals sign. */
    public val padBeforeEq: String
        get() = attribute.padBeforeEq

    /** The whitespace after the equals sign. */
    public val padAfterEq: String
        get() = attribute.padAfterEq

    /** This attribute as it was written. */
    override fun toString(): String = attribute.serialize()
}

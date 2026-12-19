import com.fenakhay.kwikibot.wikitext.node.Argument as ParsedArgument

/** A template's argument, `{{{name|default}}}`. */
@JsExport
public class Argument internal constructor(internal val argument: ParsedArgument) {

    /** The argument's name, as written between the braces. */
    public val name: Wikitext
        get() = Wikitext(argument.name)

    /** What to use when the argument is not supplied, or `null` when the markup names nothing. */
    public val defaultValue: Wikitext?
        get() = argument.default?.let(::Wikitext)

    /** This argument as a node. */
    public val node: Node
        get() = Node(argument)

    /** This argument as wikitext. */
    override fun toString(): String = argument.serialize()
}

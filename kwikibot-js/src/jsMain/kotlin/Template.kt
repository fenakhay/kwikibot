import com.fenakhay.kwikibot.wikitext.node.Template as ParsedTemplate

/** A template, or a parser function, and the parameters it was given. */
@JsExport
public class Template internal constructor(internal val template: ParsedTemplate) {

    /**
     * The name as MediaWiki reads it: comments removed and whitespace trimmed, the first letter as written.
     */
    public val name: String
        get() = template.title

    /**
     * The name normalised the way MediaWiki resolves it, for comparing: `{{foo_bar}}` and `{{Template:Foo
     * bar}}` are both `"Foo bar"`, and a template from another namespace keeps its prefix, `":Foo"` for the
     * main one. `null` for a parser function or a variable.
     */
    public val key: String?
        get() = template.key

    /** The parameters, in the order written. */
    public val parameters: Array<Parameter>
        get() = template.parameters.map(::Parameter).toTypedArray()

    /** The value of parameter [name] as visible text, trimmed, or `null` when it is not given. */
    public fun get(name: String): String? = template.value(name)

    /** The value of parameter [name] as written, or `null` when it is not given. */
    public fun getRaw(name: String): String? = template.rawValue(name)

    /** Whether parameter [name] is given. */
    public fun has(name: String): Boolean = name in template

    /** This template with parameter [name] set to [value], in place when it was given and last when not. */
    public fun withParameter(name: String, value: String): Template =
        Template(template.withParameter(name, value))

    /** This template without parameter [name]. */
    public fun withoutParameter(name: String): Template = Template(template.withoutParameter(name))

    /** The name as written, comments and whitespace included. */
    public val rawName: String
        get() = template.rawName

    /** The name as wikitext, which may itself contain markup. */
    public val nameMarkup: Wikitext
        get() = Wikitext(template.name)

    /** The parameter [name], or `null` when it is not given. */
    public fun parameter(name: String): Parameter? = template.parameter(name)?.let(::Parameter)

    /** Whether this is a parser function or a variable, such as `{{#if:...}}` or `{{PAGENAME}}`. */
    public val isParserFunction: Boolean
        get() = template.isParserFunction

    /** Whether this is a parser function or a variable under [rules]. */
    public fun isParserFunctionIn(rules: TitleRules): Boolean = template.isParserFunction(rules.rules)

    /** The parser function or variable this calls, such as `#switch` or `PAGENAME`; `null` for a template. */
    public val functionName: String?
        get() = template.functionName

    /** The parser function or variable this calls, under [rules]. */
    public fun functionNameIn(rules: TitleRules): String? = template.functionName(rules.rules)

    /** What a parser function is given after its colon, such as `sa-decl` in `{{#invoke:sa-decl|show}}`. */
    public val functionArgument: String?
        get() = template.functionArgument

    /** What a parser function is given after its colon, under [rules]. */
    public fun functionArgumentIn(rules: TitleRules): String? = template.functionArgument(rules.rules)

    /** The page this transcludes, normalised under [rules], or `null` when it transcludes none. */
    public fun keyIn(rules: TitleRules): String? = template.key(rules.rules)

    /** This template as a node, to give to `Wikitext.replace` and the like. */
    public val node: Node
        get() = Node(template)

    /** The template as wikitext. */
    override fun toString(): String = template.serialize()
}

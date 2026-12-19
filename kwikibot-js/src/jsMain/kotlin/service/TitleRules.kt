import com.fenakhay.kwikibot.wikitext.TitleRules as ClientTitleRules

/** How a wiki names pages, as far as telling which page a `{{...}}` transcludes needs. */
@JsExport
public class TitleRules internal constructor(internal val rules: ClientTitleRules) {

    /** Every namespace name and alias, with the namespace's number. */
    public val namespaces: Record<String, Int>
        get() = rules.namespaces.toRecord { it }

    /** The name each namespace, by number, is written with in a key. */
    public val canonicalNames: Record<String, String>
        get() = rules.canonicalNames.mapKeys { it.key.toString() }.toRecord { it }

    /** The namespaces whose titles keep their first letter as written. */
    public val caseSensitive: Array<Int>
        get() = rules.caseSensitive.toTypedArray()

    /** The parser functions written without a `#`, such as `lc`. */
    public val functions: MagicWords
        get() = MagicWords(rules.functions)

    /** The variables, such as `PAGENAME`. */
    public val variables: MagicWords
        get() = MagicWords(rules.variables)

    /** The prefixes that save a template's expansion instead of the template, such as `subst`. */
    public val substitutions: Array<String>
        get() = rules.substitutions.toTypedArray()

    /** The other prefixes that change how a template is transcluded, such as `msg`. */
    public val modifiers: Array<String>
        get() = rules.modifiers.toTypedArray()

    /**
     * Whether a template named [title] is a parser function or a variable rather than a page. [hasArguments]
     * says whether it is given any parameters: `{{PAGENAME|x}}` transcludes a page.
     */
    public fun isParserFunction(title: String, hasArguments: Boolean = false): Boolean =
        rules.isParserFunction(title, hasArguments)

    /**
     * The page a template named [title] transcludes, normalised, or `null` for a parser function or a
     * variable. [hasArguments] says whether it is given any parameters.
     */
    public fun key(title: String, hasArguments: Boolean = false): String? = rules.key(title, hasArguments)

    /** The page [template] transcludes on this wiki, normalised, or `null` for a parser function. */
    public fun keyOf(template: Template): String? = template.template.key(rules)

    /** The templates of [wikitext] that transclude any of [names], however each is written. */
    public fun templatesIn(wikitext: Wikitext, names: Array<String>): Array<Template> =
        wikitext.markup.templates(names.toList(), rules).map(::Template).toTypedArray()
}

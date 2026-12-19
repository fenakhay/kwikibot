/** How a wiki names pages. What is left out is what every MediaWiki has. */
@JsExport
public external interface TitleRulesInit {
    /** Every namespace name and alias, with the namespace's number. */
    public val namespaces: Record<String, Int>?

    /** The name each namespace, by number, is written with in a key. */
    public val canonicalNames: Record<String, String>?

    /** The namespaces whose titles keep their first letter as written. */
    public val caseSensitive: Array<Int>?

    /** The parser functions written without a `#`. */
    public val functions: MagicWords?

    /** The variables, such as `PAGENAME`. */
    public val variables: MagicWords?

    /** The prefixes that save a template's expansion instead of the template, such as `subst`. */
    public val substitutions: Array<String>?

    /** The other prefixes that change how a template is transcluded, such as `msg`. */
    public val modifiers: Array<String>?
}

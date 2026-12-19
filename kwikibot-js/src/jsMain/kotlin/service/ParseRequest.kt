/**
 * What to parse with `wiki.render.parse`, how, and which parts of the result to report: a saved [page], or
 * unsaved [text] parsed as if it were at [context].
 */
@JsExport
public external interface ParseRequest {
    /** A saved page to parse. */
    public val page: String?

    /** Unsaved wikitext to parse. */
    public val text: String?

    /** The title to parse [text] as, which decides what relative links and `PAGENAME` mean. */
    public val context: String?

    /**
     * Which parts of the result to report, from `"text"`, `"links"`, `"templates"`, `"categories"`,
     * `"images"`, `"external-links"`, `"limit-report"`, `"toc-data"` and the deprecated `"sections"`.
     * `contents` unless given.
     */
    public val properties: Array<ParseProperty>?

    /** Unsaved templates or modules to parse with. */
    public val sandbox: TemplateSandboxOptions?

    /** The revision to parse [text] as, which `{{REVISIONID}}` reads. As a preview unless given. */
    public val revision: Double?

    /** Which of the wiki's parsers to use, `"legacy"` or `"parsoid"`. Left to the wiki unless given. */
    public val parser: ParserName?
}

/** Which text a replacement may touch. Prose's is what is left out: only headings are in unless opened up. */
@JsExport
public external interface TextScopeOptions {
    /** Text inside `{{template}}` names and parameters, and the names of `{{{arguments}}}`. */
    public val templates: Boolean?

    /** The target of a `[[link|text]]`, as opposed to its display text. */
    public val linkTargets: Boolean?

    /** Text inside `<!-- comments -->`. */
    public val comments: Boolean?

    /** Text inside `<nowiki>`, `<pre>` and other tags MediaWiki does not parse. */
    public val rawTags: Boolean?

    /** Text in `== headings ==`; in unless this says otherwise. */
    public val headings: Boolean?

    /** Text inside tag attributes. */
    public val tagAttributes: Boolean?
}

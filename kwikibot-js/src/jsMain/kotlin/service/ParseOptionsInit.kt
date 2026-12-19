/** What a wiki's configuration changes about how its wikitext parses. What is left out is Wikimedia's. */
@JsExport
public external interface ParseOptionsInit {
    /** The tags whose bodies the preprocessor steps over, without their brackets. */
    public val extensionTags: Array<String>?

    /** The extension tags whose body is itself wikitext, such as `ref`. */
    public val parsedTags: Array<String>?

    /** The extension tags whose body has only its templates expanded, such as `inputbox`. */
    public val preprocessedTags: Array<String>?

    /** The HTML elements the wiki allows. */
    public val htmlTags: Array<String>?

    /** The URL schemes that make a link. */
    public val protocols: Array<String>?

    /** Whether `-{ }-` is markup. */
    public val languageConversion: Boolean?

    /** The names of the File namespace. */
    public val fileNamespaces: Array<String>?
}

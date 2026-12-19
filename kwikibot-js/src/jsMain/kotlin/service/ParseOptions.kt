import com.fenakhay.kwikibot.wikitext.ParseOptions as ClientParseOptions
import com.fenakhay.kwikibot.wikitext.Wikitext as Parser

/** What a wiki's configuration changes about how its wikitext parses, from `wiki.parseOptions()`. */
@JsExport
public class ParseOptions internal constructor(internal val options: ClientParseOptions) {

    /** The tags whose bodies the preprocessor steps over, without their brackets. */
    public val extensionTags: Array<String>
        get() = options.extensionTags.toTypedArray()

    /** The extension tags whose body is itself wikitext, such as `ref`. */
    public val parsedTags: Array<String>
        get() = options.parsedTags.toTypedArray()

    /** The extension tags whose body has only its templates expanded, such as `inputbox`. */
    public val preprocessedTags: Array<String>
        get() = options.preprocessedTags.toTypedArray()

    /** The HTML elements the wiki allows. */
    public val htmlTags: Array<String>
        get() = options.htmlTags.toTypedArray()

    /** The URL schemes that make a link. */
    public val protocols: Array<String>
        get() = options.protocols.toTypedArray()

    /** Whether `-{ }-` is markup. */
    public val languageConversion: Boolean
        get() = options.languageConversion

    /** The names of the File namespace. */
    public val fileNamespaces: Array<String>
        get() = options.fileNamespaces.toTypedArray()

    /** Parses [text] the way the wiki these options came from reads it. */
    public fun parse(text: String): Wikitext = Wikitext(Parser.parse(text, options))
}

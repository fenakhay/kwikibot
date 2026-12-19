import com.fenakhay.kwikibot.wikitext.node.Parameter as ParsedParameter

/** One parameter of a template. */
@JsExport
public class Parameter internal constructor(internal val parameter: ParsedParameter) {

    /** The name as MediaWiki reads it, or for a positional parameter its number. */
    public val name: String
        get() = parameter.key

    /** Whether the name was written, as in `name=value`, rather than implied by position. */
    public val named: Boolean
        get() = parameter.showKey

    /** The value as visible text, trimmed. */
    public val value: String
        get() = parameter.value.text.trim()

    /** The value as written, whitespace, comments and markup included. */
    public val rawValue: String
        get() = parameter.rawValue

    /** The name as written, or `null` for a positional parameter, which has none written. */
    public val rawName: String?
        get() = parameter.rawKey

    /** The name as wikitext, which for a positional parameter is its number. */
    public val nameMarkup: Wikitext
        get() = Wikitext(parameter.name)

    /** The value as wikitext. */
    public val valueMarkup: Wikitext
        get() = Wikitext(parameter.value)

    /** The parameter as wikitext. */
    override fun toString(): String = parameter.serialize()
}

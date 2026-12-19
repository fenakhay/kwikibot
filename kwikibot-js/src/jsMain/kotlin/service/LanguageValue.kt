/** Text in one language, as labels, descriptions and lemmas are stored. */
@JsExport
public class LanguageValue(
    /** The language code, or `"mul"` for a value that applies to all. */
    public val language: String,
    /** The text. */
    public val value: String,
)

/** One match of a regular expression in the text, as a replacement is given it. */
@JsExport
public class TextMatch internal constructor(private val match: MatchResult) {

    /** The text matched. */
    public val value: String
        get() = match.value

    /** Each group's text, the whole match first; `""` for a group that took no part. */
    public val groups: Array<String>
        get() = match.groupValues.toTypedArray()

    /** Where the match starts in the piece of text it was found in. */
    public val index: Int
        get() = match.range.first
}

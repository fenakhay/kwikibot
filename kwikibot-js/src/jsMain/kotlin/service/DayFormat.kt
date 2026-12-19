import com.fenakhay.kwikibot.model.page.DatePages

/** How one language titles its pages about a calendar day. */
@JsExport
public class DayFormat(
    /** The month names in this language, January first. */
    public val months: Array<String>,
    /** `$day` and `$month` are replaced; `$ordinal` is the day with its suffix, if any. */
    public val pattern: String,
    /** The suffix on the first of the month, where a language uses one, such as `"er"` in French. */
    public val firstOrdinal: String? = null,
) {
    internal constructor(
        format: DatePages.DayFormat
    ) : this(format.months.toTypedArray(), format.pattern, format.firstOrdinal)
}

import com.fenakhay.kwikibot.client.service.ExpandedText as ClientExpandedText

/** What `expandTexts` made of one text. */
@JsExport
public class ExpandedText internal constructor(private val expanded: ClientExpandedText) {

    /** The expanded wikitext. */
    public val text: String
        get() = expanded.text

    /** The categories it would put a page in, without their prefix; none when they were not asked for. */
    public val categories: Array<String>
        get() = expanded.categories.toTypedArray()
}

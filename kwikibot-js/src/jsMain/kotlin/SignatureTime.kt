import com.fenakhay.kwikibot.model.SignatureTime as FoundSignature
import kotlin.js.Date

/** The time of one signature, and where it is in the text. */
@JsExport
public class SignatureTime internal constructor(private val found: FoundSignature) {

    /** When it was signed. */
    public val date: Date
        get() = Date(found.instant.toEpochMilliseconds().toDouble())

    /** The timestamp as written. */
    public val text: String
        get() = found.text

    /** Where the timestamp starts in the text, counted in UTF-16 code units as JavaScript counts them. */
    public val start: Int
        get() = found.range.first

    /** Where the timestamp ends, just past its last code unit. */
    public val end: Int
        get() = found.range.last + 1

    /** The language whose format matched. */
    public val language: String
        get() = found.language
}

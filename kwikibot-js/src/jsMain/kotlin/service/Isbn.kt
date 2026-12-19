import com.fenakhay.kwikibot.wikitext.Isbn as ClientIsbn

/** An ISBN whose check digit adds up. */
@JsExport
public class Isbn internal constructor(private val isbn: ClientIsbn) {

    /** The digits, without hyphens or spaces, with any check character in upper case. */
    public val normalised: String
        get() = isbn.normalised

    /** Whether this is the thirteen-digit form. */
    public val isIsbn13: Boolean
        get() = isbn.isIsbn13

    /** This ISBN as thirteen digits. */
    public fun toIsbn13(): Isbn = Isbn(isbn.toIsbn13())

    /** The digits. */
    override fun toString(): String = isbn.toString()
}

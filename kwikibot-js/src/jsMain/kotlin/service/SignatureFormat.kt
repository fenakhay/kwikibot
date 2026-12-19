import com.fenakhay.kwikibot.model.SignatureFormat as ClientSignatureFormat
import kotlin.js.RegExp

/** One wiki's signature format. */
@JsExport
public class SignatureFormat internal constructor(internal val format: ClientSignatureFormat) {

    /** The pattern this format matches. */
    public val pattern: RegExp
        get() = regExpOf(format.pattern)

    /** Every timestamp in [wikitext] this format matches. Comments are left out. */
    public fun findAll(wikitext: String): Array<SignatureTime> =
        format.findAll(wikitext).map(::SignatureTime).toTypedArray()
}

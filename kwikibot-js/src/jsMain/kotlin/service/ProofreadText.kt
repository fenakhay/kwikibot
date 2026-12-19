import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.client.service.ProofreadQuality as ClientProofreadQuality
import com.fenakhay.kwikibot.client.service.ProofreadText as ClientProofreadText

/**
 * A page in the `Page:` namespace, split into the parts a bot edits separately.
 *
 * @param header everything inside the opening `<noinclude>`, after the quality marker.
 * @param body the transcribed text, which is what a reader of the book sees.
 * @param footer everything inside the closing `<noinclude>`.
 * @param quality `"without-text"`, `"not-proofread"`, `"problematic"`, `"proofread"` or `"validated"`, absent
 *   where the wiki did not say.
 * @param proofreader who last set the quality.
 */
@JsExport
public class ProofreadText(
    header: String,
    body: String,
    footer: String,
    quality: ProofreadQuality? = null,
    proofreader: String? = null,
) {
    private val text =
        ClientProofreadText(
            header,
            body,
            footer,
            quality?.let { enumArgument<ClientProofreadQuality>("quality", it.unsafeCast<String>()) },
            proofreader,
        )

    /** Everything inside the opening `<noinclude>`, after the quality marker. */
    public val header: String
        get() = text.header

    /** The transcribed text, which is what a reader of the book sees. */
    public val body: String
        get() = text.body

    /** Everything inside the closing `<noinclude>`. */
    public val footer: String
        get() = text.footer

    /** How far the page has been proofread, as the constructor takes it, or `null`. */
    public val quality: ProofreadQuality?
        get() = text.quality?.argumentName().unsafeCast<ProofreadQuality?>()

    /** The number ProofreadPage stores for the quality, or `null`. */
    public val qualityLevel: Int?
        get() = text.quality?.level

    /** Who last set the quality. A bot should not rewrite it: it is a claim about a person. */
    public val proofreader: String?
        get() = text.proofreader

    /** This page with a different body and everything else untouched. */
    public fun withBody(body: String): ProofreadText =
        ProofreadText(text.header, body, text.footer, quality, text.proofreader)

    /** The wikitext. A page read and not changed comes back exactly as it was. */
    public fun serialize(): String = text.serialize()
}

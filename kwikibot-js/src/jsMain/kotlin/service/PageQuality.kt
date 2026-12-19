import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.service.ProofreadQuality as ClientProofreadQuality

/** How far one scanned page has got through proofreading. */
@JsExport
public class PageQuality
internal constructor(
    /** The page. */
    public val title: String,
    private val found: ClientProofreadQuality,
) {
    /** `"without-text"`, `"not-proofread"`, `"problematic"`, `"proofread"` or `"validated"`. */
    public val quality: ProofreadQuality
        get() = found.argumentName().unsafeCast<ProofreadQuality>()

    /** The number ProofreadPage stores, from 0 to 4, in the order of progress. */
    public val level: Int
        get() = found.level
}

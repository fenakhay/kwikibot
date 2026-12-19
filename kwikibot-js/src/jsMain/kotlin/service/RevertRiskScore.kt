import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.model.RevertRiskScore as ClientRevertRiskScore

/** How likely an edit to a Wikipedia article is to be reverted. */
@JsExport
public class RevertRiskScore internal constructor(private val score: ClientRevertRiskScore) {

    /** `"language-agnostic"` or `"multilingual"`. */
    public val model: RevertRiskModel
        get() = score.model.argumentName().unsafeCast<RevertRiskModel>()

    /** The database name of the wiki it is on, such as `"enwiki"`. */
    public val wiki: String
        get() = score.wiki

    /** Whether the model predicts a revert. */
    public val prediction: Boolean
        get() = score.prediction

    /** How likely it thinks a revert is, from 0 to 1. */
    public val probability: Double
        get() = score.probability

    /** The model's version, such as `"3"`. */
    public val modelVersion: String
        get() = score.modelVersion
}

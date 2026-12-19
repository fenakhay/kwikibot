import com.fenakhay.kwikibot.client.model.EditQualityScore as ClientEditQualityScore

/** Whether an edit is damaging, or was made in good faith, as a revscoring model judges it. */
@JsExport
public class EditQualityScore internal constructor(private val score: ClientEditQualityScore) {

    /** The model, such as `"enwiki-damaging"`. */
    public val model: String
        get() = score.model

    /** What the model predicts at its own threshold. */
    public val prediction: Boolean
        get() = score.prediction

    /** How likely the model thinks the answer is yes, from 0 to 1. */
    public val trueProbability: Double
        get() = score.trueProbability

    /** How likely it thinks the answer is no. */
    public val falseProbability: Double
        get() = score.falseProbability

    /** The model's version, such as `"0.5.1"`. */
    public val modelVersion: String
        get() = score.modelVersion
}

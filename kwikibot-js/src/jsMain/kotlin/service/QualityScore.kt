import com.fenakhay.kwikibot.client.model.QualityScore as ClientQualityScore

/** The quality of an article, or of a new page as a draft, at a revision. */
@JsExport
public class QualityScore internal constructor(private val score: ClientQualityScore) {

    /** The model, such as `"enwiki-articlequality"`. */
    public val model: String
        get() = score.model

    /** The class the model thinks most likely, such as `"FA"`. */
    public val prediction: String
        get() = score.prediction

    /** How likely it thinks each class is, from 0 to 1. */
    public val probabilities: Record<String, Double>
        get() = score.probabilities.toRecord { it }

    /** The model's version, such as `"0.9.2"`. */
    public val modelVersion: String
        get() = score.modelVersion
}

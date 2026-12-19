package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.RevisionId

/**
 * Whether an edit is damaging, or was made in good faith, as one of the revscoring models judges it.
 *
 * Both are probabilities from a classifier trained on past edits that editors labelled, and both are
 * advisory: a high damaging score is a reason for a person to look at an edit, not proof of vandalism.
 */
public data class EditQualityScore(
    /** The revision scored. */
    val revision: RevisionId,
    /** The model that scored it, `enwiki-damaging` or `enwiki-goodfaith`. */
    val model: String,
    /** What the model predicts at its own threshold: `true` for damaging, or for made in good faith. */
    val prediction: Boolean,
    /** How likely the model thinks it is that the answer is yes, from 0 to 1. */
    val trueProbability: Double,
    /** How likely it thinks the answer is no, which is the rest. */
    val falseProbability: Double,
    /** The version of the model, `0.5.1`. */
    val modelVersion: String,
)

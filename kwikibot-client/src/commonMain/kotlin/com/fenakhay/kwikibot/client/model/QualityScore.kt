package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.RevisionId

/**
 * The quality of an article, or of a new page as a draft, as one of the revscoring models judges the text at
 * a revision.
 *
 * The classes are the wiki's own: `Stub`, `Start`, `C`, `B`, `GA` and `FA` for an article on the English
 * Wikipedia, and `OK`, `spam`, `vandalism` and `attack` for a draft. Advisory, like every score.
 */
public data class QualityScore(
    /** The revision scored. */
    val revision: RevisionId,
    /** The model that scored it, `enwiki-articlequality` or `enwiki-draftquality`. */
    val model: String,
    /** The class the model thinks most likely. */
    val prediction: String,
    /** How likely it thinks each class is, from 0 to 1, by the class's name. */
    val probabilities: Map<String, Double>,
    /** The version of the model, `0.9.2`. */
    val modelVersion: String,
)

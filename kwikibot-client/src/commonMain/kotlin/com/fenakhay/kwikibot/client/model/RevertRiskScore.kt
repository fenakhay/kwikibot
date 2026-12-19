package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.RevisionId

/**
 * How likely an edit to a Wikipedia article is to be reverted, as a revert risk model judges it.
 *
 * Advisory: a revert is what editors did to edits like this one, not a verdict on this one.
 */
public data class RevertRiskScore(
    /** The revision scored. */
    val revision: RevisionId,
    /** The model that scored it. */
    val model: RevertRiskModel,
    /** The database name of the wiki it is on, as LiftWing read it: `enwiki`. */
    val wiki: String,
    /** Whether the model predicts a revert, at its own threshold of 0.5. */
    val prediction: Boolean,
    /** How likely it thinks a revert is, from 0 to 1. */
    val probability: Double,
    /** The version of the model, `3`. */
    val modelVersion: String,
)

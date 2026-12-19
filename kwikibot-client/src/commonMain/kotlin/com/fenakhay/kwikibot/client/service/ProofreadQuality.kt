package com.fenakhay.kwikibot.client.service

/**
 * The level the extension stores for [ProofreadQuality.WITHOUT_TEXT].
 *
 * The levels are named at the top level rather than in a companion, because an enum constructor cannot see
 * its own companion object, and a bare 3 in that position is the kind of number that gets edited into the
 * wrong case.
 */
private const val WITHOUT_TEXT_LEVEL = 0

/** The level the extension stores for [ProofreadQuality.NOT_PROOFREAD]. */
private const val NOT_PROOFREAD_LEVEL = 1

/** The level the extension stores for [ProofreadQuality.PROBLEMATIC]. */
private const val PROBLEMATIC_LEVEL = 2

/** The level the extension stores for [ProofreadQuality.PROOFREAD]. */
private const val PROOFREAD_LEVEL = 3

/** The level the extension stores for [ProofreadQuality.VALIDATED]. */
private const val VALIDATED_LEVEL = 4

/**
 * How far a scanned page has got through proofreading.
 *
 * The numbers are the ones the ProofreadPage extension stores, and the order is the order of progress — which
 * is why this is comparable: a bot that only touches pages below [PROOFREAD] says so as a comparison rather
 * than as a set of numbers.
 */
public enum class ProofreadQuality(
    /** The number ProofreadPage stores, which is what makes these comparable. */
    public val level: Int
) {
    /** No text: an image with nothing transcribed. */
    WITHOUT_TEXT(WITHOUT_TEXT_LEVEL),

    /** Text exists but nobody has checked it — usually raw OCR. */
    NOT_PROOFREAD(NOT_PROOFREAD_LEVEL),

    /** Something is wrong with it and somebody said so. */
    PROBLEMATIC(PROBLEMATIC_LEVEL),

    /** One person has proofread it against the scan. */
    PROOFREAD(PROOFREAD_LEVEL),

    /** A second person has confirmed it. */
    VALIDATED(VALIDATED_LEVEL);

    /** Reading a quality back from the number the extension stores. */
    public companion object {
        /** The quality of a level number, or `null` if the extension reports one nobody knows. */
        public fun of(level: Int): ProofreadQuality? = entries.firstOrNull { it.level == level }
    }
}

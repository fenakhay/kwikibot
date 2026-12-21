package com.fenakhay.kwikibot.bot.run

/**
 * What a run did.
 *
 * Counts rather than a list of every outcome: a category sweep is hundreds of thousands of pages, and one
 * object per page would grow with the run. `Pending` is the worst of them, holding the new text *and* the
 * old.
 *
 * A caller that wants every outcome takes [BotRunBuilder.onOutcome], which is given each one as it happens.
 */
public data class BotReport(
    /** How many pages were handled. */
    val processed: Int = 0,
    /** How many edits were saved. */
    val saved: Int = 0,
    /** How many edits were computed but not sent, which is every edit in a dry run. */
    val pending: Int = 0,
    /** How many were left alone, whether deliberately or because they did not exist. */
    val skipped: Int = 0,
    /** How many the wiki refused. */
    val refused: Int = 0,
    /** How many failed for a reason that was not about the page. */
    val failed: Int = 0,
    /**
     * The refusals and failures, up to [PROBLEM_LIMIT] of them.
     *
     * The counts above stay exact however many are kept here; [problemsTruncated] says when this list is not.
     */
    val problems: List<PageOutcome> = emptyList(),
    /** Whether the run ended early; [stopReason] says why. */
    val stopped: Boolean = false,
    /** How many pages taken from the source were not worked on because the run had stopped. */
    val notAttempted: Int = 0,
    /** Why the run stopped, or `null` if it did not. */
    val stopReason: StopReason? = null,
    /**
     * How many pages from the source were left out because a run into the same [BotRunBuilder.state] had
     * already finished them, when [BotRunBuilder.resume] is set. They are not in [processed].
     */
    @IntroducedAt("1.5.0") val resumed: Int = 0,
) {

    /** Whether there were more refusals and failures than [problems] holds. */
    val problemsTruncated: Boolean
        get() = refused + failed > problems.size

    /** Whether every page was handled without a refusal or a failure. */
    val clean: Boolean
        get() = refused == 0 && failed == 0

    override fun toString(): String =
        "processed=$processed saved=$saved pending=$pending skipped=$skipped " +
            "refused=$refused failed=$failed" +
            (if (resumed > 0) " resumed=$resumed" else "") +
            if (stopped)
                " (stopped early${stopReason?.let { ": ${it.name.lowercase()}" }.orEmpty()}, " +
                    "$notAttempted not attempted)"
            else ""

    /** How many refusals and failures a report keeps. */
    public companion object {
        /** The cap on [problems]. */
        public const val PROBLEM_LIMIT: Int = 100
    }
}

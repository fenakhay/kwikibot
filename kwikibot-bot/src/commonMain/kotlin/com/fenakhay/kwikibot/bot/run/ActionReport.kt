package com.fenakhay.kwikibot.bot.run

/**
 * What an [actionRun] did, in counts, as [BotReport] says what a [botRun] did.
 *
 * @property processed how many pages were handled.
 * @property done how many actions were done.
 * @property pending how many a dry run would have done.
 * @property skipped how many pages were left alone.
 * @property failed how many failed.
 * @property problems the failures, up to [BotReport.PROBLEM_LIMIT] of them.
 * @property stopped whether the run ended early; [stopReason] says why.
 * @property notAttempted how many pages taken from the source were not tried because the run had stopped.
 * @property stopReason why the run stopped, or `null` if it did not.
 * @property resumed how many pages a resumed run left out as done by an earlier one.
 */
public data class ActionReport(
    val processed: Int = 0,
    val done: Int = 0,
    val pending: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val problems: List<ActionOutcome.Failed> = emptyList(),
    val stopped: Boolean = false,
    val notAttempted: Int = 0,
    val stopReason: StopReason? = null,
    val resumed: Int = 0,
) {
    /** Whether every page was handled without a failure. */
    val clean: Boolean
        get() = failed == 0

    /** Whether there were more failures than [problems] holds. */
    val problemsTruncated: Boolean
        get() = failed > problems.size

    override fun toString(): String =
        "processed=$processed done=$done pending=$pending skipped=$skipped failed=$failed" +
            (if (resumed > 0) " resumed=$resumed" else "") +
            if (stopped) {
                " (stopped early${stopReason?.let { ": ${it.label}" }.orEmpty()}, $notAttempted not attempted)"
            } else {
                ""
            }
}

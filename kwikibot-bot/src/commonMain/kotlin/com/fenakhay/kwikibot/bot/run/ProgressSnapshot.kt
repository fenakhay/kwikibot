package com.fenakhay.kwikibot.bot.run

import kotlin.time.Duration

/**
 * Where a run stands at one moment, as a [ProgressDisplay] is given it to draw.
 *
 * @property processed how many pages the run has worked through.
 * @property resumed how many pages it left out as done by an earlier run into the same state.
 * @property total how many pages the run will see, once something says: the source, the limit, or the bot.
 * @property wouldChange how many edits a dry run would have saved.
 * @property saved how many edits were saved.
 * @property unchanged how many pages needed no edit.
 * @property skipped how many pages were left alone, or did not exist.
 * @property failed how many pages failed or had their edit refused.
 * @property notAttempted how many pages the run took from its source but stopped before working on.
 * @property elapsed how long the run has been going.
 * @property perSecond how many pages a second it has done lately.
 * @property timeLeft how long it will take at the pace it has kept, or `null` while there is nothing to go
 *   on.
 * @property done whether the run has ended.
 * @property found how many pages the source has given so far, while it is still listing them and no [total]
 *   is known, or `null`.
 */
public class ProgressSnapshot
internal constructor(
    public val processed: Int,
    public val resumed: Int,
    public val total: Int?,
    public val wouldChange: Int,
    public val saved: Int,
    public val unchanged: Int,
    public val skipped: Int,
    public val failed: Int,
    public val notAttempted: Int,
    public val elapsed: Duration,
    public val perSecond: Double,
    public val timeLeft: Duration?,
    public val done: Boolean,
    public val found: Int? = null,
) {
    /** The pages the run has got through, its own and those an earlier run did. */
    public val handled: Int
        get() = processed + resumed

    /** How much of [total] has been got through, from 0 to 1, or `null` while the total is not known. */
    public val fraction: Double?
        get() = total?.let { if (it <= 0) 1.0 else (handled.toDouble() / it).coerceIn(0.0, 1.0) }

    /**
     * How far the run has come, how fast it is going and how long it has left, as the plain line writes them:
     * `3,120/7,410 42.5/s 1m41s left`.
     */
    public fun paceText(): String = pace(this).joinToString(SEPARATOR)

    /** What has happened to the pages so far, by name, leaving out what has not happened at all. */
    public val counts: List<Pair<String, Int>>
        get() =
            listOf(
                    "would change" to wouldChange,
                    "saved" to saved,
                    "unchanged" to unchanged,
                    "skipped" to skipped,
                    "failed" to failed,
                    "not attempted" to notAttempted,
                    "resumed" to resumed,
                )
                .filter { it.second > 0 }
}

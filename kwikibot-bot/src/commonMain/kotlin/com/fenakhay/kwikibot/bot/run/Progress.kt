@file:Suppress("TooManyFunctions")

package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.standardError
import com.fenakhay.kwikibot.bot.untilDone
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.io.Sink

/**
 * The one sink on standard error the plain display draws on by default, told apart from any other by
 * identity.
 */
internal val standardErrorLine: Sink by lazy { standardError() }

/**
 * A one-line progress display.
 *
 * Fed one outcome at a time, as a run hands them to [BotRunBuilder.onOutcome], or by the run itself as its
 * [BotRunBuilder.progress]; it is not for several threads at once, though [above] may be called from any.
 *
 * ```
 * [████████▍           ] 42.1%  3,120/7,410  42.5/s  1m41s left  would change 87  skipped 3,001  failed 2
 * ```
 *
 * A dry run counts its edits as "would change", a saving run as "saved". The rate is over the last ten
 * seconds, so it follows a run that speeds up or is throttled. The time left is over the last minute, so a
 * run whose edits are throttled to one every ten seconds and whose reads are not still settles on an
 * estimate, and it stops at [maxEdits] where the run will.
 *
 * The plain display is drawn on standard error, so a run's diffs can be piped somewhere while the progress
 * stays on the terminal, and only when standard error is a terminal. It is rewritten in place and cleared to
 * the end of the line each time, cut to the terminal's width, and drawn at most five times a second. While it
 * is drawn, what kotlin-logging writes, and on the JVM what is written to `System.err`, goes above it.
 *
 * @param total how many pages the run will see, when known, for a bar and the time left.
 * @param display what draws it.
 * @param timeSource the clock the rate and the redraws are measured on.
 */
public class Progress(
    total: Int?,
    private val display: ProgressDisplay,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {

    /**
     * A progress display drawn as one line on [sink].
     *
     * @param total how many pages the run will see, when known, for a bar and the time left.
     * @param sink where the line is drawn: standard error by default, and then only when it is a terminal.
     * @param enabled whether to draw anything.
     * @param width the widest the line may be, or [ProgressDisplay.FOLLOW_TERMINAL] to follow the terminal.
     * @param timeSource the clock the rate and the redraws are measured on.
     */
    public constructor(
        total: Int?,
        sink: Sink = standardErrorLine,
        enabled: Boolean = true,
        width: Int = ProgressDisplay.FOLLOW_TERMINAL,
        timeSource: TimeSource = TimeSource.Monotonic,
    ) : this(total, ProgressDisplay.line(sink, width, enabled), timeSource)

    /**
     * How many pages the run will see, or `null` while nothing says. A run sets it from its source and limit.
     */
    public var total: Int? = total

    /** How many edits the run may make at most, at which it stops; the time left counts on it. */
    public var maxEdits: Int? = null

    /**
     * Whether the common flags made this one rather than the bot. When the bot also records the run's
     * outcomes in a progress of its own, this one steps aside after the first, so the bot's is the one drawn.
     */
    internal var automatic: Boolean = false

    private var superseded = false

    private val lock = SpinLock()
    private val started = timeSource.markNow()
    private var drawn: TimeMark? = null
    private var guard: (() -> Unit)? = null

    private var processed = 0
    private var wouldChange = 0
    private var saved = 0
    private var unchanged = 0
    private var skipped = 0
    private var failed = 0
    private var notAttempted = 0
    private var resumed = 0
    private var found = 0

    /** How far the run had come at recent moments, oldest first, for the rate and the time left. */
    private val samples = ArrayDeque<Sample>()

    /** Counts [outcome], and redraws if it has not been drawn for a moment. */
    @OptIn(ExperimentalAtomicApi::class)
    public fun record(outcome: PageOutcome): Unit = lock.withLock {
        if (!automatic) RecordedByBot.last.store(outcome)
        if (outcome !is PageOutcome.NotAttempted) processed++
        when (outcome) {
            is PageOutcome.Pending -> wouldChange++
            is PageOutcome.Saved -> saved++
            is PageOutcome.Unchanged -> unchanged++
            is PageOutcome.Skipped,
            is PageOutcome.Missing -> skipped++
            is PageOutcome.Refused,
            is PageOutcome.Failed -> failed++
            is PageOutcome.NotAttempted -> notAttempted++
        }
        redrawIfDue()
    }

    /** Counts a page an earlier run into the same state already did, which the run leaves out. */
    internal fun resumedOne(): Unit = lock.withLock {
        resumed++
        redrawIfDue()
    }

    /**
     * Counts one page of an [actionRun] and redraws if it is time: an action done counts as saved, one a dry
     * run would make as would change.
     */
    public fun record(outcome: ActionOutcome): Unit = lock.withLock {
        if (outcome !is ActionOutcome.NotAttempted) processed++
        when (outcome) {
            is ActionOutcome.Pending -> wouldChange++
            is ActionOutcome.Done -> saved++
            is ActionOutcome.Skipped -> skipped++
            is ActionOutcome.Failed -> failed++
            is ActionOutcome.NotAttempted -> notAttempted++
        }
        redrawIfDue()
    }

    /** Counts a page the source gave, which the run has not necessarily got to yet. */
    internal fun foundOne(): Unit = lock.withLock { found++ }

    /** Makes the pages the source gave, with those resumed, the total, now that the source has no more. */
    internal fun sourceEnded(): Unit = lock.withLock { if (total == null) total = found + resumed }

    /** Writes the final line and moves to the next, so later output starts cleanly. */
    public fun finish(): Unit = lock.withLock {
        if (!superseded) display.finish(snapshot(done = true))
        release()
    }

    /**
     * Steps aside if the bot recorded [outcome], which this one recorded first, in a progress of its own: the
     * run calls it after handing the outcome to [BotRunBuilder.onOutcome].
     */
    @OptIn(ExperimentalAtomicApi::class)
    internal fun stepAsideIfBotRecorded(outcome: PageOutcome): Unit = lock.withLock {
        if (!automatic || superseded || RecordedByBot.last.load() !== outcome) return@withLock
        superseded = true
        release()
    }

    /**
     * Writes the final line with what only [report] knows, the pages a resumed run left out as already done,
     * and moves to the next. They count toward the bar, since they are pages of the total that need nothing
     * more. Takes the place of [finish], as a run's [BotRunBuilder.onFinished].
     */
    public fun finish(report: BotReport) {
        lock.withLock { resumed = report.resumed }
        finish()
    }

    /** Clears the progress, runs [write], which prints something, and draws the progress again below it. */
    public fun <T> above(write: () -> T): T = display.above(write)

    /** Where the run stands now. */
    public fun snapshot(): ProgressSnapshot = lock.withLock { snapshot(done = false) }

    private fun redrawIfDue() {
        val last = drawn
        if (last != null && last.elapsedNow() < REDRAW) return
        if (superseded) return
        drawn = timeSource.markNow()
        if (display.visible && guard == null) guard = guardOutput(::aboveForLogs)
        display.show(snapshot(done = false))
    }

    /** Stops routing other output around this display, as when it ends or another takes its place. */
    internal fun release() {
        guard?.invoke()
        guard = null
    }

    private fun aboveForLogs(write: () -> Unit) {
        if (superseded) write() else display.above(write)
    }

    private fun snapshot(done: Boolean): ProgressSnapshot {
        val elapsed = started.elapsedNow()
        val handled = processed + resumed
        samples.addLast(Sample(elapsed, handled, wouldChange + saved))
        while (samples.size > 2 && elapsed - samples[1].at > ESTIMATE_WINDOW) samples.removeFirst()

        val pace = rateOver(elapsed, RATE_WINDOW, Sample::pages)
        val timeLeft = if (done) null else timeLeft(elapsed, handled, pace)
        return ProgressSnapshot(
            processed = processed,
            resumed = resumed,
            total = total,
            wouldChange = wouldChange,
            saved = saved,
            unchanged = unchanged,
            skipped = skipped,
            failed = failed,
            notAttempted = notAttempted,
            elapsed = elapsed,
            perSecond = pace,
            timeLeft = timeLeft,
            done = done,
            found = (found + resumed).takeIf { total == null && found > processed },
        )
    }

    /**
     * How long the run has left: the longer of how long its pages take at the pace it has kept, and how long
     * the edits among them take at the pace edits have been saved, which throttling holds steady while reads
     * come in bursts. Edits to come are judged by the share of pages that needed one, up to [maxEdits].
     */
    private fun timeLeft(elapsed: Duration, handled: Int, pace: Double): Duration? {
        val pageRate = rateOver(elapsed, ESTIMATE_WINDOW, Sample::pages).takeIf { it > 0.0 } ?: pace
        val left = pagesLeft(handled)?.takeIf { it > 0 && pageRate > 0.0 } ?: return null
        val edits = wouldChange + saved
        val editRate = rateOver(elapsed, ESTIMATE_WINDOW, Sample::edits)
        val editsLeft =
            if (edits > 0) {
                val share = left * edits / processed
                maxEdits?.let { minOf(share, (it - edits).coerceAtLeast(0).toDouble()) } ?: share
            } else {
                0.0
            }
        val byEdits = if (editRate > 0.0) editsLeft / editRate else 0.0
        return maxOf(left / pageRate, byEdits).seconds
    }

    /**
     * The pages still to go: to the end of [total], or to where [maxEdits] stops the run, judging by the
     * share of pages that have needed an edit so far, whichever comes first.
     */
    private fun pagesLeft(handled: Int): Double? {
        val toTotal = total?.let { (it - handled).coerceAtLeast(0).toDouble() }
        val edits = wouldChange + saved
        val most = maxEdits
        val toCap =
            if (most != null && edits > 0) (most - edits).coerceAtLeast(0) * processed.toDouble() / edits
            else null
        return listOfNotNull(toTotal, toCap).minOrNull()
    }

    /**
     * What [count] reads a second over the last [window], or since the start while the run is younger than
     * that; nothing in its first second.
     */
    private fun rateOver(elapsed: Duration, window: Duration, count: (Sample) -> Int): Double {
        val now = count(samples.last())
        val since = samples.first { elapsed - it.at <= window }
        val span = elapsed - since.at
        return when {
            elapsed < MIN_WINDOW -> 0.0
            elapsed <= window || span < MIN_WINDOW -> now / elapsed.toDouble(DurationUnit.SECONDS)
            else -> (now - count(since)) / span.toDouble(DurationUnit.SECONDS)
        }
    }

    /** How far the run had come at [at]: [pages] handled and [edits] made or that would be. */
    private class Sample(val at: Duration, val pages: Int, val edits: Int)

    private companion object {
        private val REDRAW = 200.milliseconds
        private val RATE_WINDOW = 10.seconds
        private val ESTIMATE_WINDOW = 60.seconds
        private val MIN_WINDOW = 1.seconds
    }
}

/** The last outcome a progress the bot made itself recorded, for a run to see that the bot draws its own. */
@OptIn(ExperimentalAtomicApi::class)
internal object RecordedByBot {
    val last: AtomicReference<PageOutcome?> = AtomicReference(null)
}

/** How far the run has come, how fast it is going, and how long it has left. */
internal fun pace(snapshot: ProgressSnapshot): List<String> {
    val total = snapshot.total
    val left = snapshot.timeLeft
    val found = snapshot.found
    val position =
        when {
            total != null -> "${grouped(snapshot.handled)}/${grouped(total)}"
            found != null -> "${grouped(snapshot.handled)}/${grouped(found)}+"
            else -> "${grouped(snapshot.processed)} pages"
        }
    return listOfNotNull(position, rate(snapshot.perSecond), left?.let { "${duration(it)} left" })
}

/**
 * [perSecond] in whichever unit keeps a figure worth reading: a second, a minute, or an hour, so that a bot
 * saving an edit every ten seconds shows `6.0/min` rather than `0.1/s`.
 */
internal fun rate(perSecond: Double): String? =
    when {
        perSecond <= 0.0 -> null
        perSecond >= 1.0 -> "${tenths(perSecond)}/s"
        perSecond * SECONDS_PER_MINUTE >= 1.0 -> "${tenths(perSecond * SECONDS_PER_MINUTE)}/min"
        else -> "${tenths(perSecond * SECONDS_PER_HOUR)}/h"
    }

/** [time] as a few figures: `1h05m`, `2m41s`, `9s`; a part of a second still counts as one. */
internal fun duration(time: Duration): String {
    val whole = ceil(time.toDouble(DurationUnit.SECONDS)).toLong()
    val hours = whole / SECONDS_PER_HOUR
    val minutes = whole % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val rest = whole % SECONDS_PER_MINUTE
    return when {
        hours > 0 -> "${hours}h${twoDigits(minutes)}m"
        minutes > 0 -> "${minutes}m${twoDigits(rest)}s"
        else -> "${rest}s"
    }
}

/**
 * A lock for the moments it takes to write a line, which a run's thread and a logging one may want at once.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class SpinLock {
    private val held = AtomicBoolean(false)

    /** Takes the lock if nobody holds it, and says whether it did. */
    private val take: () -> Boolean = { held.compareAndSet(expectedValue = false, newValue = true) }

    inline fun <T> withLock(block: () -> T): T {
        untilDone(take)
        try {
            return block()
        } finally {
            held.store(false)
        }
    }
}

/**
 * Sends what is written to standard error by other means, while a progress display is drawn, through [above],
 * so it lands above the display rather than through it. Returns what puts things back as they were.
 */
internal expect fun guardOutput(above: (() -> Unit) -> Unit): () -> Unit

internal const val SEPARATOR = "  "

private const val SECONDS_PER_MINUTE = 60L

private const val SECONDS_PER_HOUR = 3600L

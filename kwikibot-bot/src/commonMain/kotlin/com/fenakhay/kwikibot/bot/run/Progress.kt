@file:Suppress("TooManyFunctions")

package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.standardError
import com.fenakhay.kwikibot.bot.standardErrorIsTerminal
import com.fenakhay.kwikibot.bot.terminalColumns
import com.fenakhay.kwikibot.bot.terminalDrawsUnicode
import com.fenakhay.kwikibot.net.environmentVariable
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
import kotlinx.io.writeString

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

/**
 * Draws a run's progress: the plain line [line] gives, or anything else that shows a [ProgressSnapshot].
 *
 * [show] is called at most a few times a second and [finish] once, never two at once. [above] writes other
 * output above what is drawn, so that log lines and progress do not tear each other.
 */
public interface ProgressDisplay {

    /**
     * Whether this draws anything, so that a run need not route its other output around it when it does not.
     */
    public val visible: Boolean
        get() = true

    /** Draws [snapshot] in place of what was drawn before. */
    public fun show(snapshot: ProgressSnapshot)

    /** Draws the final [snapshot] and leaves it, so that later output starts below it. */
    public fun finish(snapshot: ProgressSnapshot)

    /** Clears what is drawn, runs [write], which prints something, and draws it again below. */
    public fun <T> above(write: () -> T): T = write()

    /** The plain display. */
    public companion object {
        /** A [line] width that follows the terminal's, as it is resized. */
        public const val FOLLOW_TERMINAL: Int = 0

        /**
         * One line on [sink], rewritten in place, as [Progress] draws it unless told otherwise.
         *
         * Drawn on standard error by default, and only when that is a terminal: a run whose standard error
         * goes to a file or a pipe draws nothing there. A [sink] given here is drawn on whatever it is.
         *
         * @param sink where the line is drawn.
         * @param width the widest the line may be, or [FOLLOW_TERMINAL].
         * @param enabled whether to draw anything.
         */
        public fun line(
            sink: Sink = standardErrorLine,
            width: Int = FOLLOW_TERMINAL,
            enabled: Boolean = true,
        ): ProgressDisplay =
            LineDisplay(sink, enabled && (sink !== standardErrorLine || stderrDraws()), width)
    }
}

/**
 * The one sink on standard error the plain display draws on by default, told apart from any other by
 * identity.
 */
internal val standardErrorLine: Sink by lazy { standardError() }

private fun stderrDraws(): Boolean = standardErrorIsTerminal() && environmentVariable("TERM") != "dumb"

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
        val REDRAW = 200.milliseconds
        val RATE_WINDOW = 10.seconds
        val ESTIMATE_WINDOW = 60.seconds
        val MIN_WINDOW = 1.seconds
    }
}

/** The last outcome a progress the bot made itself recorded, for a run to see that the bot draws its own. */
@OptIn(ExperimentalAtomicApi::class)
internal object RecordedByBot {
    val last: AtomicReference<PageOutcome?> = AtomicReference(null)
}

/**
 * The plain display: one line on [sink], each time written over the last from its start and cleared to its
 * end, so that a line shorter than the one before leaves nothing of it behind.
 */
internal class LineDisplay(private val sink: Sink, private val enabled: Boolean, private val width: Int) :
    ProgressDisplay {

    private val lock = SpinLock()
    private val unicode = terminalDrawsUnicode()
    private var lastLine: String? = null
    private var columns: Int? = null
    private var measured: TimeMark? = null

    override val visible: Boolean
        get() = enabled

    override fun show(snapshot: ProgressSnapshot) {
        if (!enabled) return
        lock.withLock { draw(line(snapshot, currentWidth(), unicode), done = false) }
    }

    override fun finish(snapshot: ProgressSnapshot) {
        if (!enabled) return
        lock.withLock {
            draw(line(snapshot, currentWidth(), unicode), done = true)
            lastLine = null
        }
    }

    override fun <T> above(write: () -> T): T {
        if (!enabled) return write()
        return lock.withLock {
            val line = lastLine
            if (line != null) {
                sink.writeString("\r$ERASE")
                sink.flush()
            }
            val result = write()
            if (line != null) draw(line, done = false)
            result
        }
    }

    private fun draw(line: String, done: Boolean) {
        lastLine = line
        sink.writeString("\r$line$ERASE")
        if (done) sink.writeString("\n")
        sink.flush()
    }

    /** The width to fit the line to: the one given, or the terminal's, asked again every few seconds. */
    private fun currentWidth(): Int {
        if (width != ProgressDisplay.FOLLOW_TERMINAL) return width
        val last = measured
        if (last == null || last.elapsedNow() >= MEASURE_AGAIN) {
            columns = terminalColumns() ?: terminalWidth(otherwise = DEFAULT_WIDTH)
            measured = TimeSource.Monotonic.markNow()
        }
        return columns ?: DEFAULT_WIDTH
    }

    private companion object {
        const val ERASE = "\u001B[K"
        const val DEFAULT_WIDTH = 100
        val MEASURE_AGAIN = 2.seconds
    }
}

/**
 * [snapshot] as one line no wider than [width]. The bar is narrowed to make room, then dropped, then the
 * counts and the pace are dropped from the end one whole item at a time, so that no figure is ever cut short;
 * only a line too narrow for the share done is cut. The bar is drawn in eighths of a cell where [unicode]
 * allows, and in `#` and `-` where it does not.
 */
internal fun line(snapshot: ProgressSnapshot, width: Int, unicode: Boolean = true): String {
    val room = width - 1
    val fraction = snapshot.fraction
    val items =
        listOfNotNull(fraction?.let { "${tenths(it * PERCENT)}%" }) +
            pace(snapshot) +
            snapshot.counts.map { [label, value] -> "$label ${grouped(value)}" }
    val text = items.joinToString(SEPARATOR)
    val cells = minOf(BAR_WIDTH, room - text.length - SEPARATOR.length - 2)
    if (fraction != null && cells >= NARROWEST_BAR) return bar(fraction, unicode, cells) + SEPARATOR + text
    var kept = items
    while (kept.size > 1 && kept.joinToString(SEPARATOR).length > room) kept = kept.dropLast(1)
    return kept.joinToString(SEPARATOR).take(room.coerceAtLeast(0))
}

/** How far the run has come, how fast it is going, and how long it has left. */
private fun pace(snapshot: ProgressSnapshot): List<String> {
    val total = snapshot.total
    val left = snapshot.timeLeft
    return listOfNotNull(
        total?.let { "${grouped(snapshot.handled)}/${grouped(it)}" }
            ?: snapshot.found?.let { "${grouped(snapshot.handled)}/${grouped(it)}+" }
            ?: "${grouped(snapshot.processed)} pages",
        rate(snapshot.perSecond),
        left?.let { "${duration(it)} left" },
    )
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

/** A bar [cells] wide, filled to [fraction] in eighths of a cell, or in whole `#` cells. */
internal fun bar(fraction: Double, unicode: Boolean, cells: Int = BAR_WIDTH): String {
    val eighths = (fraction * cells * EIGHTHS).toInt().coerceIn(0, cells * EIGHTHS)
    if (!unicode) {
        val filled = eighths / EIGHTHS
        return "[${"#".repeat(filled)}${"-".repeat(cells - filled)}]"
    }
    val full = eighths / EIGHTHS
    val part = eighths % EIGHTHS
    val partial = if (part > 0) PARTS[part - 1].toString() else ""
    val empty = cells - full - partial.length
    return "[${"█".repeat(full)}$partial${" ".repeat(empty)}]"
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

    inline fun <T> withLock(block: () -> T): T {
        var acquired = held.compareAndSet(expectedValue = false, newValue = true)
        while (!acquired) acquired = held.compareAndSet(expectedValue = false, newValue = true)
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

private const val SEPARATOR = "  "
private const val BAR_WIDTH = 20
private const val NARROWEST_BAR = 10
private const val EIGHTHS = 8
private const val PERCENT = 100.0
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
private const val PARTS = "▏▎▍▌▋▊▉"

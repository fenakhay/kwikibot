package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.standardErrorIsTerminal
import com.fenakhay.kwikibot.bot.terminalColumns
import com.fenakhay.kwikibot.bot.terminalDrawsUnicode
import com.fenakhay.kwikibot.net.environmentVariable
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.io.Sink
import kotlinx.io.writeString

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

private fun stderrDraws(): Boolean = drawsOn(standardErrorIsTerminal(), environmentVariable("TERM"))

/**
 * Whether a line is drawn on standard error: when it [isTerminal], and not one that `TERM`, [term], calls
 * dumb, which cannot rewrite a line in place.
 */
internal fun drawsOn(isTerminal: Boolean, term: String?): Boolean = isTerminal && term != "dumb"

/**
 * The plain display: one line on [sink], each time written over the last from its start and cleared to its
 * end, so that a line shorter than the one before leaves nothing of it behind.
 *
 * @param sink where the line is drawn.
 * @param enabled whether to draw anything.
 * @param width the widest the line may be, or [ProgressDisplay.FOLLOW_TERMINAL].
 * @param terminal how many columns the terminal reports, or `null` when it cannot be asked.
 * @param variables reads an environment variable, for the `COLUMNS` a terminal that cannot be asked leaves.
 * @param timeSource the clock the terminal is asked again by.
 */
internal class LineDisplay(
    private val sink: Sink,
    private val enabled: Boolean,
    private val width: Int,
    private val terminal: () -> Int? = ::terminalColumns,
    private val variables: (String) -> String? = ::environmentVariable,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : ProgressDisplay {

    private val lock = SpinLock()
    private val unicode = terminalDrawsUnicode()
    private var lastLine: String? = null
    private var columns = DEFAULT_WIDTH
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
            columns = terminal() ?: terminalWidth(DEFAULT_WIDTH, variables)
            measured = timeSource.markNow()
        }
        return columns
    }

    private companion object {
        const val ERASE = "\u001B[K"
        const val DEFAULT_WIDTH = 100
        private val MEASURE_AGAIN = 2.seconds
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

private const val BAR_WIDTH = 20

private const val NARROWEST_BAR = 10

private const val EIGHTHS = 8

private const val PERCENT = 100.0

private const val PARTS = "▏▎▍▌▋▊▉"

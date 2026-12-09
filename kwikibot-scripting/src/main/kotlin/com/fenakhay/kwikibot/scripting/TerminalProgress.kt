package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.run.Progress
import com.fenakhay.kwikibot.bot.run.ProgressDisplay
import com.fenakhay.kwikibot.bot.run.ProgressSnapshot
import com.github.ajalt.mordant.animation.Animation
import com.github.ajalt.mordant.animation.animation
import com.github.ajalt.mordant.rendering.OverflowWrap
import com.github.ajalt.mordant.rendering.Size
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.rendering.Whitespace
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.horizontalLayout
import com.github.ajalt.mordant.terminal.StandardTerminalInterface
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.widgets.ProgressBar
import com.github.ajalt.mordant.widgets.Text
import java.io.Console
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * A display that draws a run's progress with Mordant on this terminal, as `sweep` does, or `null` when
 * standard output is not a terminal it can draw on, for the plain line on standard error to be drawn instead.
 *
 * ```
 * wiki.botRun(options.stopPolicy(wiki)) {
 *     options.applyTo(this, wiki)
 *     terminalProgress()?.let { progress = Progress(total = null, display = it) }
 *     …
 * }
 * ```
 */
public fun terminalProgress(): ProgressDisplay? =
    TerminalProgress.forTerminal(Terminal(terminalInterface = ConsoleTerminal))

/**
 * A run's progress drawn by Mordant, as `sweep` draws it on a terminal: a coloured bar, the share done, the
 * pace, and the counts, with what was saved in green, what would change in yellow and what failed in red.
 *
 * It is fitted to the terminal's width each time it is drawn, as the plain line is: the bar narrows, then
 * goes, then the counts and the pace go from the end one whole item at a time, so that no figure is cut
 * short. It is drawn below anything printed through [terminal] meanwhile; what is printed otherwise goes
 * above it by way of [Progress.above]. It draws on standard output, so it is for a terminal whose standard
 * output is one, which [forTerminal] checks.
 */
internal class TerminalProgress(private val terminal: Terminal) : ProgressDisplay {

    private val lock = Any()
    private val animation: Animation<ProgressSnapshot> = terminal.animation { widget(it) }
    private var last: ProgressSnapshot? = null

    override fun show(snapshot: ProgressSnapshot) {
        synchronized(lock) {
            last = snapshot
            animation.update(snapshot)
        }
    }

    override fun finish(snapshot: ProgressSnapshot) {
        synchronized(lock) {
            last = null
            animation.update(snapshot)
            animation.stop()
        }
    }

    override fun <T> above(write: () -> T): T =
        synchronized(lock) {
            val drawn = last
            if (drawn != null) animation.clear()
            try {
                write()
            } finally {
                if (drawn != null) animation.update(drawn)
            }
        }

    private fun widget(snapshot: ProgressSnapshot): Widget {
        val room = terminal.size.width - 1
        val fraction = snapshot.fraction
        val items = items(snapshot)
        val plain = items.joinToString(SEPARATOR) { it.first }
        val cells = minOf(BAR_WIDTH, room - plain.length - 1)
        if (fraction == null || cells < NARROWEST_BAR) return text(fitted(items, room))
        return horizontalLayout {
            spacing = 1
            cell(ProgressBar(total = BAR_STEPS, completed = (fraction * BAR_STEPS).toLong(), width = cells))
            cell(text(items))
        }
    }

    private fun text(items: List<Pair<String, String>>): Text =
        Text(
            items.joinToString(SEPARATOR) { it.second },
            whitespace = Whitespace.PRE,
            overflowWrap = OverflowWrap.TRUNCATE,
        )

    private fun fitted(items: List<Pair<String, String>>, room: Int): List<Pair<String, String>> {
        var kept = items
        while (kept.size > 1 && kept.joinToString(SEPARATOR) { it.first }.length > room) kept =
            kept.dropLast(1)
        return kept
    }

    /** Each part of the line, plain to measure it and styled to draw it. */
    private fun items(snapshot: ProgressSnapshot): List<Pair<String, String>> {
        val share = snapshot.fraction?.let { "%.1f%%".format(it * PERCENT) }
        val pace = snapshot.paceText().split(SEPARATOR).filter { it.isNotEmpty() }
        val counts =
            snapshot.counts.map { [label, value] ->
                val count = "$label ${"%,d".format(value)}"
                count to
                    when (label) {
                        "saved" -> green(count)
                        "would change" -> yellow(count)
                        "failed" -> red(count)
                        else -> dim(count)
                    }
            }
        return (listOfNotNull(share) + pace).map { it to it } + counts
    }

    /** Making one for a terminal. */
    companion object {
        private const val SEPARATOR = "  "
        private const val BAR_WIDTH = 24
        private const val NARROWEST_BAR = 10
        private const val BAR_STEPS = 10_000L
        private const val PERCENT = 100.0

        /**
         * A Mordant display on [terminal] when its standard output is a terminal it can animate, or `null`,
         * for the plain line on standard error to be drawn instead.
         */
        fun forTerminal(terminal: Terminal): TerminalProgress? =
            if (terminal.terminalInfo.outputInteractive) TerminalProgress(terminal) else null
    }
}

/**
 * The terminal as the JDK itself sees it, so that Mordant loads no native library to ask, which JDK 24 and
 * later warn about on standard error. Whether it is a terminal comes from [System.console], and its size from
 * `stty`, asked again at most every two seconds so that drawing stays cheap and a resized window is followed.
 */
internal object ConsoleTerminal : StandardTerminalInterface() {

    private val lock = Any()
    private val remeasure = 2.seconds
    private var size: Size? = null
    private var measured: TimeMark? = null

    override fun stdoutInteractive(): Boolean = consoleIsTerminal()

    override fun stdinInteractive(): Boolean = consoleIsTerminal()

    override fun getTerminalSize(): Size? =
        synchronized(lock) {
            val last = measured
            if (last == null || last.elapsedNow() >= remeasure) {
                size = sttySize()
                measured = TimeSource.Monotonic.markNow()
            }
            size
        }

    private fun consoleIsTerminal(): Boolean {
        val console = System.console() ?: return false
        return runCatching { Console::class.java.getMethod("isTerminal").invoke(console) as Boolean }
            .getOrDefault(true)
    }

    private fun sttySize(): Size? {
        if (System.getProperty("os.name").orEmpty().startsWith("Windows")) return null
        return runCatching {
            val process =
                ProcessBuilder("sh", "-c", "stty size < /dev/tty")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            val answer = process.inputStream.bufferedReader().readText()
            if (!process.waitFor(STTY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) process.destroy()
            val [rows, columns] = answer.trim().split(' ').map { it.toInt() }
            Size(width = columns, height = rows).takeIf { columns > 0 && rows > 0 }
        }
            .getOrNull()
    }

    private const val STTY_TIMEOUT_SECONDS = 2L
}

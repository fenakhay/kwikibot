package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.Progress
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.terminal.TerminalRecorder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** A run's progress drawn by Mordant on a terminal. */
class TerminalProgressTest {

    private fun ref(title: String) = PageRef(WikiId("testwiki"), Title.Local(Namespace.MAIN, title))

    private val clock = TestTimeSource()

    @Test
    fun `it draws the share done the pace and the counts and leaves the last of them`() {
        val recorder = TerminalRecorder(ansiLevel = AnsiLevel.NONE, width = 120, outputInteractive = true)
        val display = TerminalProgress.forTerminal(Terminal(terminalInterface = recorder)).shouldNotBeNull()
        val progress = Progress(total = 4, display = display, timeSource = clock)

        clock += 1.seconds
        progress.record(PageOutcome.Saved(ref("a"), RevisionId(1)))
        clock += 1.seconds
        progress.record(PageOutcome.Unchanged(ref("b")))
        progress.finish()

        val drawn = recorder.stdout()
        drawn shouldContain "50.0%"
        drawn shouldContain "2/4"
        drawn shouldContain "saved 1"
        drawn shouldContain "unchanged 1"
    }

    @Test
    fun `what is written meanwhile goes above it`() {
        val recorder = TerminalRecorder(ansiLevel = AnsiLevel.NONE, width = 120, outputInteractive = true)
        val terminal = Terminal(terminalInterface = recorder)
        val progress =
            Progress(total = 2, display = TerminalProgress.forTerminal(terminal)!!, timeSource = clock)
        progress.record(PageOutcome.Unchanged(ref("a")))

        progress.above { terminal.println("a log line") }
        progress.finish()

        val drawn = recorder.stdout()
        drawn shouldContain "a log line"
        (drawn.indexOf("a log line") < drawn.lastIndexOf("1/2")) shouldBe true
    }

    /** The recorder keeps each drawing after the one before it, with nothing between them. */
    @Test
    fun `a narrow terminal loses the bar and then whole counts but never cuts a figure short`() {
        val recorder = TerminalRecorder(ansiLevel = AnsiLevel.NONE, width = 30, outputInteractive = true)
        val display = TerminalProgress.forTerminal(Terminal(terminalInterface = recorder)).shouldNotBeNull()
        val progress = Progress(total = 10, display = display, timeSource = clock)

        progress.record(PageOutcome.Unchanged(ref("a")))
        progress.record(PageOutcome.Saved(ref("b"), RevisionId(1)))
        progress.finish()

        recorder.stdout().trimEnd() shouldEndWith "10.0%  1/10  unchanged 1" + "20.0%  2/10  saved 1"
    }

    @Test
    fun `the double spaces between the parts are kept`() {
        val recorder = TerminalRecorder(ansiLevel = AnsiLevel.NONE, width = 120, outputInteractive = true)
        val display = TerminalProgress.forTerminal(Terminal(terminalInterface = recorder)).shouldNotBeNull()
        val progress = Progress(total = 4, display = display, timeSource = clock)

        progress.record(PageOutcome.Unchanged(ref("a")))
        progress.finish()

        recorder.stdout() shouldContain "25.0%  1/4  unchanged 1"
    }

    @Test
    fun `a run that is not on a terminal asks for no native library and gets the plain line`() {
        ConsoleTerminal.stdoutInteractive() shouldBe false
        ConsoleTerminal.stdinInteractive() shouldBe false
        terminalProgress().shouldBeNull()
        val size = ConsoleTerminal.getTerminalSize()
        (size == null || size.width > 0) shouldBe true
        ConsoleTerminal.getTerminalSize() shouldBe size
    }

    @Test
    fun `a terminal whose output is not one it can animate gets the plain line instead`() {
        val recorder = TerminalRecorder(ansiLevel = AnsiLevel.NONE, outputInteractive = false)

        TerminalProgress.forTerminal(Terminal(terminalInterface = recorder)).shouldBeNull()
    }
}

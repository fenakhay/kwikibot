package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.terminalDrawsUnicode
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString

/** How a run's progress is drawn: precisely, in place, and around other output. */
class ProgressDrawingTest {

    private fun ref(title: String) = PageRef(WikiId("testwiki"), Title.Local(Namespace.MAIN, title))

    private val clock = TestTimeSource()

    private fun Buffer.text(): String = copy().readString()

    private fun snapshot(processed: Int, total: Int?, perSecond: Double = 0.0) =
        ProgressSnapshot(processed, 0, total, 0, 0, processed, 0, 0, 0, 1.seconds, perSecond, null, false)

    @Test
    fun `the bar fills in eighths of a cell and the share done is shown to a tenth`() {
        bar(0.0, unicode = true) shouldBe "[${" ".repeat(20)}]"
        bar(0.5, unicode = true) shouldBe "[${"█".repeat(10)}${" ".repeat(10)}]"
        bar(1.0 / 160, unicode = true) shouldBe "[▏${" ".repeat(19)}]"
        bar(7.0 / 160, unicode = true) shouldBe "[▉${" ".repeat(19)}]"
        bar(1.0, unicode = true) shouldBe "[${"█".repeat(20)}]"
        bar(0.5, unicode = false) shouldBe "[${"#".repeat(10)}${"-".repeat(10)}]"

        line(snapshot(processed = 421, total = 1000), width = 200) shouldContain "42.1%  421/1,000"
    }

    @Test
    fun `a line narrows its bar before dropping it and never cuts a figure short`() {
        val counted = snapshot(processed = 421, total = 1000)
        val text = "42.1%  421/1,000  unchanged 421"

        line(counted, width = 200) shouldBe "${bar(0.421, unicode = true)}  $text"
        line(counted, width = text.length + 15) shouldBe "${bar(0.421, unicode = true, cells = 10)}  $text"
        line(counted, width = text.length + 14) shouldBe text
        line(counted, width = text.length) shouldBe "42.1%  421/1,000"
        line(counted, width = 5) shouldBe "42.1"
    }

    @Test
    fun `a line that follows the terminal fits whatever width it finds there`() {
        val out = Buffer()
        val display = ProgressDisplay.line(sink = out)

        display.show(snapshot(processed = 1, total = 10))
        display.finish(snapshot(processed = 10, total = 10))

        val drawn = out.text().split("\r").filter { it.isNotEmpty() }
        drawn.size shouldBe 2
        drawn.last() shouldEndWith "\u001B[K\n"
        drawn.last() shouldContain "100.0%  10/10"
    }

    @Test
    fun `what is written before anything is drawn or with drawing off is written alone`() {
        val out = Buffer()
        ProgressDisplay.line(sink = out, width = 200).above { out.writeString("first\n") } shouldBe Unit
        ProgressDisplay.line(sink = out, width = 200, enabled = false).above { 42 } shouldBe 42

        out.text() shouldBe "first\n"
    }

    @Test
    fun `a long run's time left is given in hours and minutes`() {
        duration(3725.seconds) shouldBe "1h02m"
        duration(161.seconds) shouldBe "2m41s"
        duration(0.2.seconds) shouldBe "1s"
    }

    @Test
    fun `a slow rate is given per minute or per hour so it does not read as nothing`() {
        rate(42.5) shouldBe "42.5/s"
        rate(0.1) shouldBe "6.0/min"
        rate(1.0 / 600) shouldBe "6.0/h"
        rate(0.0) shouldBe null
    }

    @Test
    fun `each drawing clears the rest of the line so a shorter one leaves nothing behind`() {
        val out = Buffer()
        val progress = Progress(total = 10, sink = out, width = 200, timeSource = clock)

        progress.record(PageOutcome.Unchanged(ref("a")))

        out.text() shouldBe "\r${line(progress.snapshot(), 200, terminalDrawsUnicode())}\u001B[K"
    }

    @Test
    fun `what is written above the progress clears it first and draws it again after`() {
        val out = Buffer()
        val progress = Progress(total = 10, sink = out, width = 200, timeSource = clock)
        progress.record(PageOutcome.Unchanged(ref("a")))
        val drawn = out.text()
        out.clear()

        progress.above { out.write("a log line\n".encodeToByteArray()) }

        out.text() shouldBe "\r\u001B[Ka log line\n$drawn"
    }

    @Test
    fun `the time left stops where the edit cap will stop the run`() {
        val out = Buffer()
        val progress = Progress(total = null, sink = out, width = 200, timeSource = clock)
        progress.maxEdits = 10

        repeat(4) {
            clock += 1.seconds
            progress.record(
                if (it % 2 == 0) PageOutcome.Saved(ref("p$it"), RevisionId(it.toLong()))
                else PageOutcome.Unchanged(ref("p$it"))
            )
        }

        progress.snapshot().timeLeft shouldBe 16.seconds
        out.text().split("\r").last() shouldContain "16s left"
    }

    @Test
    fun `the time left does not jump with a page that took longer than the rest`() {
        val progress = Progress(total = 100, sink = Buffer(), width = 200, timeSource = clock)

        repeat(30) {
            clock += 1.seconds
            progress.record(PageOutcome.Unchanged(ref("p$it")))
        }
        val steady = progress.snapshot().timeLeft
        clock += 10.seconds
        progress.record(PageOutcome.Saved(ref("slow"), RevisionId(1)))

        steady shouldBe 70.seconds
        val after = progress.snapshot().timeLeft!!
        (after.inWholeSeconds in 69..90) shouldBe true
    }

    @Test
    fun `the plain line on standard error is drawn only when that is a terminal`() {
        ProgressDisplay.line().visible shouldBe false
        ProgressDisplay.line(sink = Buffer()).visible shouldBe true
    }

    @Test
    fun `the flags' progress steps aside for one the bot records the same outcomes in`() {
        val flags = Buffer()
        val own = Buffer()
        val automatic =
            Progress(total = 3, sink = flags, width = 200, timeSource = clock).also { it.automatic = true }
        val mine = Progress(total = 3, sink = own, width = 200, timeSource = clock)

        val first = PageOutcome.Unchanged(ref("a"))
        automatic.record(first)
        mine.record(first)
        automatic.stepAsideIfBotRecorded(first)
        val drawnByFlags = flags.text()
        clock += 1.seconds
        val second = PageOutcome.Unchanged(ref("b"))
        automatic.record(second)
        mine.record(second)
        automatic.finish()
        mine.finish()

        drawnByFlags shouldContain "1/3"
        flags.text() shouldBe drawnByFlags
        own.text() shouldContain "2/3"
    }

    @Test
    fun `the flags' progress keeps drawing when the bot records nothing of its own`() {
        val flags = Buffer()
        val automatic =
            Progress(total = 2, sink = flags, width = 200, timeSource = clock).also { it.automatic = true }

        val outcome = PageOutcome.Unchanged(ref("a"))
        automatic.record(outcome)
        automatic.stepAsideIfBotRecorded(outcome)
        automatic.finish()

        flags.text().split("\r").last() shouldContain "1/2"
    }

    @Test
    fun `a snapshot tells how far the run has come in words a display can reuse`() {
        val progress = Progress(total = 4, sink = Buffer(), width = 200, timeSource = clock)
        clock += 2.seconds
        progress.record(PageOutcome.Saved(ref("a"), RevisionId(1)))
        progress.record(PageOutcome.Skipped(ref("b"), "why"))

        val snapshot = progress.snapshot()

        snapshot.fraction shouldBe 0.5
        snapshot.counts shouldBe listOf("saved" to 1, "skipped" to 1)
        snapshot.paceText() shouldBe "2/4  1.0/s  2s left"
    }

    @Test
    fun `the time left counts on the slower of the page pace and the pace of throttled edits`() {
        val progress = Progress(total = 1_336, sink = Buffer(), width = 200, timeSource = clock)
        var page = 0
        repeat(30) {
            clock += 1.seconds
            progress.record(PageOutcome.Saved(ref("p${page++}"), RevisionId(1)))
        }
        repeat(60) { second ->
            clock += 1.seconds
            repeat(5) { progress.record(PageOutcome.Unchanged(ref("p${page++}"))) }
            if (second % 10 == 9) progress.record(PageOutcome.Saved(ref("p${page++}"), RevisionId(1)))
        }

        val left = progress.snapshot().timeLeft!!
        (left > 900.seconds) shouldBe true
        (left < 1_200.seconds) shouldBe true
    }

    @Test
    fun `after a long pause the rate is the whole run's and a known total is not replaced`() {
        val progress = Progress(total = 50, sink = Buffer(), width = 200, timeSource = clock)
        repeat(10) {
            clock += 0.5.seconds
            progress.record(PageOutcome.Unchanged(ref("p$it")))
        }
        clock += 100.seconds
        progress.record(PageOutcome.Unchanged(ref("late")))

        progress.snapshot().perSecond shouldBe 11 / 105.0
        progress.sourceEnded()
        progress.total shouldBe 50
        progress.snapshot().found shouldBe null
    }
}

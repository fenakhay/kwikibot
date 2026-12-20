package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.buffered

private const val ERASE = "\u001B[K"

class ProgressTest {

    private fun ref(title: String) = PageRef(WikiId("testwiki"), Title.Local(Namespace.MAIN, title))

    private val clock = TestTimeSource()

    private fun progress(total: Int?, out: Sink, width: Int = 200) =
        Progress(total, sink = out, width = width, timeSource = clock)

    @Test
    fun `progress counts what happened and rewrites its line`() {
        val out = Buffer()
        val progress = progress(total = 3, out)

        progress.record(PageOutcome.Pending(ref("a"), Edit("t", "s"), "old"))
        progress.record(PageOutcome.Saved(ref("b"), RevisionId(2)))
        progress.record(PageOutcome.Skipped(ref("c"), "nothing to do"))
        progress.finish()

        val last = out.text().split("\r").last()
        last shouldContain "3/3"
        last shouldContain "would change 1"
        last shouldContain "saved 1"
        last shouldContain "skipped 1"
        last.endsWith("\n") shouldBe true
    }

    @Test
    fun `progress can be silenced`() {
        val out = Buffer()

        Progress(total = 1, sink = out, enabled = false).record(PageOutcome.Missing(ref("a")))

        out.text() shouldBe ""
    }

    @Test
    fun `a run of unknown length still reports how far it has come`() {
        val out = Buffer()

        progress(total = null, out).record(PageOutcome.Saved(ref("a"), RevisionId(2)))

        out.text() shouldContain "1 pages"
    }

    @Test
    fun `a fast run is redrawn a few times a second not once a page`() {
        val out = Buffer()
        val progress = progress(total = 1000, out)

        repeat(1000) { progress.record(PageOutcome.Unchanged(ref("p$it"))) }
        clock += 250.milliseconds
        progress.record(PageOutcome.Unchanged(ref("last")))
        progress.finish()

        out.text().count { it == '\r' } shouldBe 3
    }

    @Test
    fun `the rate and the time left follow the last few seconds`() {
        val out = Buffer()
        val progress = progress(total = 10, out)

        repeat(5) {
            clock += 1.seconds
            progress.record(PageOutcome.Unchanged(ref("p$it")))
        }

        val last = out.text().split("\r").last()
        last shouldContain "1.0/s"
        last shouldContain "5s left"
    }

    @Test
    fun `a narrow terminal loses the bar before anything else`() {
        val out = Buffer()
        val progress = progress(total = 10, out, width = 30)

        progress.record(PageOutcome.Unchanged(ref("a")))

        val line = out.text().removePrefix("\r").removeSuffix(ERASE)
        line shouldBe "10.0%  1/10  unchanged 1"
        (line.length < 30) shouldBe true
    }

    /** One column is left free, so the cursor does not wrap onto the next line. */
    @Test
    fun `a terminal too narrow even for the counts gets the share done and drops whole counts`() {
        val out = Buffer()

        progress(total = 10, out, width = 12).record(PageOutcome.Unchanged(ref("a")))

        out.text().removePrefix("\r").removeSuffix(ERASE) shouldBe "10.0%  1/10"
    }

    @Test
    fun `a refusal is counted with the failures`() {
        val out = Buffer()
        val progress = progress(total = 1, out)

        progress.record(PageOutcome.Refused(ref("a"), EditOutcome.Protected(ref("a"), "page is protected")))

        out.text() shouldContain "failed 1"
    }

    @Test
    fun `each drawing is flushed so the terminal shows it at once`() {
        val out = FlushCounting()
        val progress = Progress(total = 1, sink = out.buffered(), width = 200, timeSource = clock)

        progress.record(PageOutcome.Unchanged(ref("a")))
        progress.finish()

        out.flushes shouldBe 2
    }

    @Test
    fun `the rate leaves out what happened more than ten seconds ago`() {
        val out = Buffer()
        val progress = progress(total = null, out)

        clock += 1.seconds
        repeat(20) { progress.record(PageOutcome.Unchanged(ref("burst$it"))) }
        repeat(12) {
            clock += 1.seconds
            progress.record(PageOutcome.Unchanged(ref("p$it")))
        }

        out.text().split("\r").last() shouldContain "32 pages  1.0/s"
    }

    @Test
    fun `a run over no pages shows a full bar`() {
        val out = Buffer()
        val progress = progress(total = 0, out)

        progress.finish()

        val drawn = out.text()
        drawn shouldContain "100.0%  0/0$ERASE\n"
        drawn.startsWith("\r[") shouldBe true
    }

    @Test
    fun `the time left is shown in minutes and seconds when it is under an hour`() {
        val out = Buffer()
        val progress = progress(total = 1000, out)

        repeat(5) {
            clock += 1.seconds
            progress.record(PageOutcome.Unchanged(ref("p$it")))
        }

        out.text().split("\r").last() shouldContain "16m35s left"
    }

    @Test
    fun `the width is the one the shell reports or the fallback when it reports none that makes sense`() {
        terminalWidth(otherwise = 100) { if (it == "COLUMNS") "80" else null } shouldBe 80
        listOf(null, "0", "-5", "wide").map { columns -> terminalWidth(otherwise = 100) { columns } } shouldBe
            listOf(100, 100, 100, 100)
    }

    @Test
    fun `pages a stopped run never reached are counted apart`() {
        val out = Buffer()
        val progress = progress(total = 2, out)

        progress.record(PageOutcome.Failed(ref("a"), IllegalStateException("x")))
        progress.record(PageOutcome.NotAttempted(ref("b"), StopReason.AUTH))
        progress.finish()

        val last = out.text().split("\r").last()
        last shouldContain "1/2"
        last shouldContain "failed 1"
        last shouldContain "not attempted 1"
    }

    @Test
    fun `a run with no total counts as found only what was listed ahead of its work`() {
        val ahead = progress(total = null, Buffer())
        repeat(3) { ahead.foundOne() }
        ahead.record(PageOutcome.Unchanged(ref("a")))
        val caught = progress(total = null, Buffer())
        caught.record(PageOutcome.Unchanged(ref("a")))

        ahead.snapshot().found shouldBe 3
        caught.snapshot().found shouldBe null
    }
}

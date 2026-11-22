package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.client.service.EditBuilder
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.net.metrics.Metrics
import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

class RunRetryTest {

    private val directory = temporaryDirectory("kwikibot-retry")
    private var refusing = true
    private val failing = mutableSetOf("c")
    private val fake =
        FakePageService(
            mapOf("a" to "x", "b" to "y", "c" to "z", "Talk:d" to "w"),
            refuse = { ref ->
                if (ref.title.text == "b" && refusing) EditOutcome.Protected(ref, "locked") else null
            },
        )

    /** The fake, with an edit to a page in [failing] failing as a dropped connection would. */
    private val pages =
        object : PageService by fake {
            override suspend fun edit(ref: PageRef, block: EditBuilder.() -> Unit): EditOutcome {
                if (ref.title.text in failing) throw WikiError.Transport.RateLimited(null)
                return fake.edit(ref, block)
            }
        }

    private val all = listOf(fake.ref("a"), fake.ref("b"), fake.ref("c"), fake.ref("d", Namespace.TALK))

    private suspend fun run(
        state: RunState,
        retry: Boolean = false,
        resume: Boolean = false,
        source: List<PageRef>? = all,
        seen: MutableList<PageRef> = mutableListOf(),
    ): BotReport =
        botRun(pages, StopPolicy.NONE, null) {
            source?.let { source(it.asFlow()) }
            transform { page ->
                seen += page.ref
                Edit(page.text + "!", "s")
            }
            dryRun = false
            readConcurrency = 1
            this.state = state
            this.resume = resume
            retryFailures = retry
        }

    @Test
    fun `failures and refusals are recorded with why and cleared when the page finishes`() = runTest {
        RunState(directory).use { state ->
            run(state).failed shouldBe 1
            state.failedPages() shouldBe listOf(fake.ref("b"), fake.ref("c"))
        }
        val written = Path(directory, "failures.tsv").readText()
        written shouldContain "b\trefused\t"
        written shouldContain "locked"
        written shouldContain "c\tfailed\t"

        refusing = false
        RunState(directory).use { state ->
            run(state, source = listOf(fake.ref("b")))
            state.failedPages() shouldBe listOf(fake.ref("c"))
        }
        Path(directory, "failures.tsv").readText().lines().last { it.isNotEmpty() } shouldBe "b\tsaved"
        RunState(directory).use { it.failedPages() } shouldBe listOf(fake.ref("c"))
    }

    @Test
    fun `a page that fails again moves to where its last failure puts it`() = runTest {
        RunState(directory).use { state ->
            state.record(PageOutcome.Failed(fake.ref("a"), IllegalStateException("one")), null)
            state.record(PageOutcome.Failed(fake.ref("b"), IllegalStateException()), null)
            state.record(PageOutcome.Failed(fake.ref("a"), IllegalStateException("two\tlines\nhere")), null)
            state.failedPages() shouldBe listOf(fake.ref("b"), fake.ref("a"))
        }

        RunState(directory).use { it.failedPages() } shouldBe listOf(fake.ref("b"), fake.ref("a"))
        val written = Path(directory, "failures.tsv").readText()
        written shouldContain "b\tfailed\tIllegalStateException\t0\tb"
        written shouldContain "a\tfailed\ttwo lines here\t0\ta"
    }

    @Test
    fun `a failure line that cannot be read is passed over`() = runTest {
        RunState(directory).use { it.record(PageOutcome.Missing(fake.ref("q")), null) }
        val lines =
            listOf(
                "g\tfailed\twhy\t0\tg",
                "x\tfailed\twhy",
                "z\tfailed\twhy\tnot a number\tz",
                "y\tfailed\twhy\t0\t",
                "w\tskipped\tok\t0\tw",
                "v",
            )
        Path(directory, "failures.tsv").write(lines.joinToString("\n", postfix = "\n"))

        RunState(directory).use { it.failedPages() } shouldBe listOf(fake.ref("g"))
    }

    @Test
    fun `a state no run has bound has no failed pages`() = runTest {
        RunState(directory).use { it.failedPages() } shouldBe emptyList()
    }

    @Test
    fun `retrying failures works through only the pages that failed`() = runTest {
        RunState(directory).use { run(it) }
        refusing = false
        failing.clear()
        val seen = mutableListOf<PageRef>()

        val report = RunState(directory).use { state -> run(state, retry = true, source = null, seen = seen) }

        seen shouldBe listOf(fake.ref("b"), fake.ref("c"))
        report.saved shouldBe 2
        RunState(directory).use { it.failedPages() } shouldBe emptyList()
        fake.text("a") shouldBe "x!"
    }

    @Test
    fun `retrying failures does not read the source it was given`() = runTest {
        RunState(directory).use { run(it) }
        var listed = false
        val endless =
            flow<PageRef> {
                listed = true
                while (true) emit(fake.ref("a"))
            }

        val report =
            RunState(directory).use { state ->
                botRun(pages, StopPolicy.NONE, null) {
                    source(endless)
                    transform { null }
                    this.state = state
                    retryFailures = true
                }
            }

        listed shouldBe false
        report.processed shouldBe 2
    }

    @Test
    fun `retrying failures needs a state`() = runTest {
        assertFailsWith<IllegalArgumentException> {
                botRun(pages, StopPolicy.NONE, null) {
                    transform { null }
                    retryFailures = true
                }
            }
            .message shouldBe "retryFailures needs a state, whose failures to retry"
    }

    @Test
    fun `a page in a namespace is named again in its namespace`() = runTest {
        failing += "d"

        RunState(directory).use { run(it, source = listOf(fake.ref("d", Namespace.TALK))) }

        RunState(directory).use { it.failedPages() } shouldBe listOf(fake.ref("d", Namespace.TALK))
        Path(directory, "failures.tsv").readText() shouldContain "Talk:d\tfailed\t"
    }

    @Test
    fun `a resumed run reports the pages it left out as done`() = runTest {
        RunState(directory).use { run(it) }

        val report = RunState(directory).use { run(it, resume = true) }

        report.resumed shouldBe 2
        report.processed shouldBe 2
        report.toString() shouldContain "resumed=2"
    }

    @Test
    fun `a run that resumed nothing does not say so`() = runTest {
        val report = RunState(directory).use { run(it, resume = true) }

        report.resumed shouldBe 0
        report.toString() shouldNotContain "resumed"
    }

    @Test
    fun `progress shows the pages a resumed run left out`() = runTest {
        RunState(directory).use { run(it) }
        val out = Buffer()
        val progress = Progress(total = all.size, sink = out, width = 200)

        RunState(directory).use { state ->
            botRun(pages, StopPolicy.NONE, null) {
                source(all.asFlow())
                transform { Edit(it.text + "!", "s") }
                dryRun = false
                readConcurrency = 1
                this.state = state
                resume = true
                onOutcome = progress::record
                onFinished = progress::finish
            }
        }

        val last = out.readString().split("\r").last()
        last shouldContain "4/4"
        last shouldContain "resumed 2"
        last shouldContain "[####################]"
    }

    @Test
    fun `metrics count the pages a resumed run left out`() = runTest {
        RunState(directory).use { run(it) }
        val metrics = Metrics()

        RunState(directory).use { state ->
            botRun(pages, StopPolicy.NONE, null) {
                source(all.asFlow())
                transform { null }
                this.state = state
                resume = true
                onFinished = metrics.finished()
            }
        }
        metrics.finished()(BotReport())

        metrics.snapshot().value("kwikibot_pages_total", "outcome" to "resumed") shouldBe 2.0
    }

    private fun Path.write(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }
}

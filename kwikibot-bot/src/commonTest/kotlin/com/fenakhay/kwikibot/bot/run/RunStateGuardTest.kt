package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

class RunStateGuardTest {

    private val directory = temporaryDirectory("kwikibot-guard")
    private val pages = FakePageService("a" to "x", "b" to "y")
    private val elsewhere = FakePageService(mapOf("a" to "x"), wiki = WikiId("otherwiki"))

    private suspend fun run(
        state: RunState,
        on: FakePageService = pages,
        version: String? = null,
    ): BotReport =
        botRun(on, StopPolicy.NONE, null) {
            source(listOf("a", "b").map { on.ref(it) }.asFlow())
            transform { Edit("new", "s") }
            this.state = state
            stateVersion = version
            resume = true
            dryRun = false
        }

    private fun header(): String = Path(directory, "state.json").readText()

    @Test
    fun `a run binds the state to the wiki its pages are on`() = runTest {
        RunState(directory).use { run(it) }

        header() shouldContain "\"wiki\":\"testwiki\""
        header() shouldContain "\"created\":\""
    }

    @Test
    fun `a state is refused a page of another wiki with both named`() = runTest {
        RunState(directory).use { run(it) }

        val error =
            assertFailsWith<IllegalArgumentException> { RunState(directory).use { run(it, elsewhere) } }

        error.message.shouldNotBeNull() shouldContain "testwiki"
        error.message.shouldNotBeNull() shouldContain "otherwiki"
        elsewhere.edits shouldBe emptyList()
    }

    @Test
    fun `a record of a page of another wiki is refused`() = runTest {
        RunState(directory).use { state ->
            state.record(PageOutcome.Missing(pages.ref("a")), null)

            assertFailsWith<IllegalArgumentException> {
                state.record(PageOutcome.Failed(elsewhere.ref("b"), IllegalStateException("x")), null)
            }
            state.failedPages() shouldBe emptyList()
        }
    }

    @Test
    fun `a run on a wiki refuses a state of another before it reads anything`() = runTest {
        RunState(directory).use { run(it) }
        var listed = false
        val wiki = FakeWiki(elsewhere, id = WikiId("otherwiki"))

        assertFailsWith<IllegalArgumentException> {
            RunState(directory).use { state ->
                wiki.botRun(StopPolicy.NONE) {
                    source(
                        flow {
                            listed = true
                            emit(elsewhere.ref("a"))
                        }
                    )
                    transform { null }
                    this.state = state
                }
            }
        }
        listed shouldBe false
    }

    @Test
    fun `a directory written before the header is taken over as it is`() = runTest {
        Path(directory, "finished.tsv").write("a\tsaved\n")

        val report = RunState(directory, "2").use { run(it) }

        report.resumed shouldBe 1
        report.saved shouldBe 1
        header() shouldContain "\"version\":\"2\""
        header() shouldContain "\"wiki\":\"testwiki\""
    }

    @Test
    fun `a new version puts the old files aside and starts afresh`() = runTest {
        RunState(directory, "1").use { run(it) }

        val report = RunState(directory, "2").use { run(it) }

        report.resumed shouldBe 0
        report.processed shouldBe 2
        val aside = Path(directory, "previous-1-1")
        Path(aside, "finished.tsv").readText() shouldContain "a\t"
        Path(aside, "state.json").readText() shouldContain "\"version\":\"1\""
        header() shouldContain "\"version\":\"2\""
        Path(directory, "finished.tsv").readText() shouldNotContain "previous"
    }

    @Test
    fun `each version put aside gets a directory of its own named safely`() = runTest {
        RunState(directory, "v/1 beta").close()
        RunState(directory, "v2").close()
        RunState(directory, "v/1 beta").close()
        RunState(directory, "v2").close()

        SystemFileSystem.list(directory).map { it.name }.filter { it.startsWith("previous") }.toSet() shouldBe
            setOf("previous-v_1_beta-1", "previous-v2-1", "previous-v_1_beta-2")
    }

    @Test
    fun `the same version or none keeps what the state holds`() = runTest {
        RunState(directory, "1").use { run(it) }

        RunState(directory, "1").use { it.finishedCount() } shouldBe 2
        RunState(directory).use { it.finishedCount() } shouldBe 2
        header() shouldContain "\"version\":\"1\""
        SystemFileSystem.list(directory).none { it.name.startsWith("previous") } shouldBe true
    }

    @Test
    fun `a state with no version takes the first one it is given`() = runTest {
        RunState(directory).use { run(it) }

        RunState(directory, "3").use { it.finishedCount() } shouldBe 2
        header() shouldContain "\"version\":\"3\""
    }

    @Test
    fun `a run's own state version puts aside what another version wrote`() = runTest {
        RunState(directory, "1").use { run(it) }

        val report = RunState(directory).use { run(it, version = "2") }

        report.resumed shouldBe 0
        report.processed shouldBe 2
        Path(directory, "previous-1-1", "finished.tsv").readText() shouldContain "b\t"
        header() shouldContain "\"version\":\"2\""
        RunState(directory).use { run(it, version = "2") }.resumed shouldBe 2
    }

    @Test
    fun `a run's state version goes on a state that had none`() = runTest {
        RunState(directory).use { run(it) }

        RunState(directory).use { run(it, version = "4") }.resumed shouldBe 2
        header() shouldContain "\"version\":\"4\""
    }

    @Test
    fun `a state version needs a state`() = runTest {
        assertFailsWith<IllegalArgumentException> {
                botRun(pages, StopPolicy.NONE, null) {
                    source(listOf(pages.ref("a")).asFlow())
                    transform { null }
                    stateVersion = "1"
                }
            }
            .message shouldBe "stateVersion needs a state to give it to"
    }

    @Test
    fun `a header that is not one is an error`() {
        listOf("not json", "[1]").forEach { text ->
            Path(directory, "state.json").write(text)

            assertFailsWith<IllegalStateException> { RunState(directory) }
                .message
                .shouldNotBeNull() shouldContain "state.json"
        }
    }

    @Test
    fun `a header missing its fields reads as unbound`() = runTest {
        Path(directory, "state.json").write("{\"wiki\":null,\"version\":7}")

        RunState(directory).use { run(it) }

        header() shouldContain "\"wiki\":\"testwiki\""
        header() shouldContain "\"version\":\"7\""
    }

    private fun Path.write(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }
}

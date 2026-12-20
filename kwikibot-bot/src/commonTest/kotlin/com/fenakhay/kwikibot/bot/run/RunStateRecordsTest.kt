package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.bot.temporaryDirectory
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** What a state records of each kind of action outcome and of failures that say little or too much. */
class RunStateRecordsTest {

    private val directory = temporaryDirectory("kwikibot-state-records")

    private fun lines(name: String): List<String> =
        Path(directory, name).readText().lines().dropLastWhile { it.isEmpty() }

    @Test
    fun `an action left alone finishes its page once and one listed or not tried records nothing`() =
        runTest {
            RunState(directory).use { state ->
                state.record(ActionOutcome.Pending(page("Etna"), "delete"))
                state.record(ActionOutcome.NotAttempted(page("Etna"), StopReason.POLICY))
                state.record(ActionOutcome.Skipped(page("Etna"), "nothing to do"))
                state.record(ActionOutcome.Done(page("Etna"), "delete"))

                state.isFinished(page("Etna")) shouldBe true
            }

            lines("finished.tsv") shouldBe listOf("Etna\tskipped")
        }

    @Test
    fun `a failure saying only spaces is named by its kind and only line breaks and tabs become spaces`() =
        runTest {
            RunState(directory).use { state ->
                state.record(PageOutcome.Failed(page("Etna"), IllegalStateException("  ")), null)
                state.record(
                    PageOutcome.Failed(page("Fuji"), IllegalStateException("a\tb\nc\rd\u000Be\u000Cf")),
                    null,
                )
            }

            val [etna, fuji] = lines("failures.tsv")
            etna shouldContain "\tfailed\tIllegalStateException\t"
            fuji shouldContain "\tfailed\ta b c d\u000Be\u000Cf\t"
        }

    @Test
    fun `a state put aside keeps the files it had and does without those it never wrote`() = runTest {
        SystemFileSystem.createDirectories(directory)
        SystemFileSystem.sink(Path(directory, "state.json")).buffered().use {
            it.writeString("""{"version":"1","created":"2026-11-01T00:00:00Z"}""")
        }
        SystemFileSystem.sink(Path(directory, "finished.tsv")).buffered().use {
            it.writeString("Etna\tsaved\n")
        }

        RunState(directory, "2").use { state -> state.failedPages().shouldBeEmpty() }

        Path(directory, "previous-1-1/finished.tsv").readText() shouldBe "Etna\tsaved\n"
        SystemFileSystem.exists(Path(directory, "previous-1-1/pins.tsv")) shouldBe false
    }
}

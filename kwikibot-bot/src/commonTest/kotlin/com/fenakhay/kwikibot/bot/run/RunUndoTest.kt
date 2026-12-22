package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** Putting back what a run recorded saving. */
class RunUndoTest {

    private val directory = temporaryDirectory("kwikibot-undo")
    private val pages = FakePageService("a" to "one", "b" to "two", "c" to "three")
    private val wiki = FakeWiki(pages)

    private suspend fun runOnce() {
        RunState(directory).use { state ->
            botRun(pages, StopPolicy.NONE, null) {
                source(listOf(pages.ref("a"), pages.ref("b")).asFlow())
                transform { Edit(it.text + " more", "adding") }
                this.state = state
                dryRun = false
            }
        }
    }

    @Test
    fun `a dry run says what would be undone and leaves a page edited since alone`() = runTest {
        runOnce()
        pages.edit(pages.ref("b")) {
            text = "two more, and a human edit"
            summary = "human"
        }

        val dry = wiki.undoRun(directory)

        dry.pending shouldBe listOf(pages.ref("a"))
        dry.editedSince shouldBe listOf(pages.ref("b"))
        dry.clean shouldBe false
        pages.text("a") shouldBe "one more"
    }

    @Test
    fun `undoing puts the pages back and a run with nothing saved is refused`() = runTest {
        runOnce()

        val report = wiki.undoRun(directory, save = true)

        report.undone.shouldContainExactlyInAnyOrder(pages.ref("a"), pages.ref("b"))
        report.clean shouldBe true
        pages.text("a") shouldBe "one"
        pages.text("b") shouldBe "two"
        assertFailsWith<IllegalArgumentException> { wiki.undoRun(temporaryDirectory("kwikibot-empty")) }
    }

    @Test
    fun `a run is undone only on the wiki its state belongs to`() = runTest {
        runOnce()
        val other = FakeWiki(pages, id = WikiId("frwiktionary"))

        assertFailsWith<IllegalArgumentException> { other.undoRun(directory, save = true) }
            .message!! shouldContain "belongs to testwiki, not to frwiktionary"
        pages.text("a") shouldBe "one more"
        SystemFileSystem.delete(Path(directory, "state.json"))
        other.undoRun(directory).pending.map { it.title.text }.shouldContainExactlyInAnyOrder("a", "b")
    }

    @Test
    fun `undoing stops when the stop policy says so`() = runTest {
        runOnce()

        val report = wiki.undoRun(directory, save = true, stopPolicy = { false })

        report.stopped shouldBe true
        report.undone shouldBe emptyList()
        pages.text("a") shouldBe "one more"
    }

    /** Adds [lines] to the run's `saves.jsonl`, as an older version or a damaged file would have them. */
    private fun appendSaves(vararg lines: String) {
        val file = Path(directory, "saves.jsonl")
        SystemFileSystem.sink(file, append = true).buffered().use { sink ->
            lines.forEach { sink.writeString(it + "\n") }
        }
    }

    @Test
    fun `pages the run created or that are gone are named and lines that are not saves are left out`() =
        runTest {
            runOnce()
            appendSaves(
                "",
                """{"title":"New page","namespace":0,"text":"New page","revision":999}""",
                """{"title":"Gone","revision":5,"previous":4}""",
                """{"title":"[[bad]]","revision":6,"previous":5}""",
                "[]",
                """{"revision":1}""",
                """{"title":"No revision"}""",
            )

            val report = wiki.undoRun(directory)

            report.created shouldBe listOf(pages.ref("New page"))
            report.gone shouldBe listOf(pages.ref("Gone"))
            report.pending.shouldContainExactlyInAnyOrder(pages.ref("a"), pages.ref("b"))
            report.clean shouldBe false
        }

    @Test
    fun `a save recorded with a namespace but no text of its title is named by its title`() = runTest {
        runOnce()
        appendSaves(
            """{"title":"Untexted","namespace":0,"revision":7,"previous":6}""",
            """{"title":"Blank","namespace":0,"text":"","revision":8,"previous":7}""",
        )

        val report = wiki.undoRun(directory)

        report.gone.shouldContainExactlyInAnyOrder(pages.ref("Untexted"), pages.ref("Blank"))
    }

    @Test
    fun `an undo is clean only when nothing was left alone or refused or stopped`() {
        val ref = pages.ref("a")

        UndoReport(undone = listOf(ref), pending = listOf(ref)).clean shouldBe true
        UndoReport(editedSince = listOf(ref)).clean shouldBe false
        UndoReport(created = listOf(ref)).clean shouldBe false
        UndoReport(gone = listOf(ref)).clean shouldBe false
        UndoReport(refused = listOf(ref to "protected")).clean shouldBe false
        UndoReport(stopped = true).clean shouldBe false
    }

    @Test
    fun `merging undoes a page edited since and a refused undo is reported with its reason`() = runTest {
        runOnce()
        pages.edit(pages.ref("b")) {
            text = "two more, and a human edit"
            summary = "human"
        }
        wiki
            .undoRun(directory, merge = true)
            .pending
            .shouldContainExactlyInAnyOrder(pages.ref("a"), pages.ref("b"))

        val refusing =
            object : PageService by pages {
                override suspend fun undo(
                    ref: PageRef,
                    revision: RevisionId,
                    summary: String,
                    through: RevisionId?,
                ): EditOutcome = EditOutcome.Protected(ref, "page is protected")
            }
        val report = FakeWiki(refusing).undoRun(directory, save = true)

        report.refused.map { it.first }.shouldContainExactlyInAnyOrder(pages.ref("a"))
        report.editedSince shouldBe listOf(pages.ref("b"))
    }

    @Test
    fun `a line that is not JSON is refused with the file named`() = runTest {
        runOnce()
        appendSaves("{not json")

        assertFailsWith<IllegalStateException> { wiki.undoRun(directory) }.message!! shouldContain
            "saves.jsonl"
    }
}

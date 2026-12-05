package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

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
    fun `undoing stops when the stop policy says so`() = runTest {
        runOnce()

        val report = wiki.undoRun(directory, save = true, stopPolicy = { false })

        report.stopped shouldBe true
        report.undone shouldBe emptyList()
        pages.text("a") shouldBe "one more"
    }
}

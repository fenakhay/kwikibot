package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer

/** Runs that meet the less common turns: reviews that rewrite, stops mid-review, pages gone, odd wikis. */
class BotRunCornersTest {

    private val pages = FakePageService("a" to "one", "b" to "two", "c" to "three")

    @Test
    fun `a review that makes an edit a section edit saves it and one that changes nothing saves none`() =
        runTest {
            val report =
                botRun(pages, StopPolicy.NONE, null) {
                    source(flowOf(pages.ref("a"), pages.ref("b")))
                    transform { Edit(it.text + " more", "adding") }
                    review = { content, edit ->
                        if (content.ref == pages.ref("a"))
                            EditDecision.Changed(edit.copy(text = "new", section = "new"))
                        else EditDecision.Changed(edit.copy(text = content.text))
                    }
                    guards = EditGuards.ALL
                    dryRun = false
                }

            report.saved shouldBe 1
            report.processed shouldBe 2
            pages.text("b") shouldBe "two"
        }

    @Test
    fun `an edit that waited for its review while the run was stopped is not attempted`() = runTest {
        val bStarted = CompletableDeferred<Unit>()
        val aStopped = CompletableDeferred<Unit>()

        val report =
            botRun(pages, StopPolicy.NONE, null) {
                source(flowOf(pages.ref("a"), pages.ref("b")))
                transform { page ->
                    if (page.ref == pages.ref("b")) {
                        bStarted.complete(Unit)
                        aStopped.await()
                    }
                    Edit(page.text + " more", "adding")
                }
                review = { content, _ ->
                    if (content.ref == pages.ref("a")) {
                        bStarted.await()
                        aStopped.complete(Unit)
                        EditDecision.Stop
                    } else {
                        EditDecision.Save
                    }
                }
                readConcurrency = 2
                dryRun = false
            }

        report.saved shouldBe 0
        report.notAttempted shouldBe 2
        report.stopReason shouldBe StopReason.POLICY
    }

    @Test
    fun `a page still being read when the run was stopped is not attempted`() = runTest {
        val bReading = CompletableDeferred<Unit>()
        val aStopped = CompletableDeferred<Unit>()
        val slow =
            object : PageService by pages {
                override suspend fun freshContents(refs: Collection<PageRef>): Map<PageRef, PageContent> {
                    if (pages.ref("b") in refs) {
                        bReading.complete(Unit)
                        aStopped.await()
                    }
                    return pages.freshContents(refs)
                }
            }

        val transformed = mutableListOf<PageRef>()
        val report =
            botRun(slow, StopPolicy.NONE, null) {
                source(flowOf(pages.ref("a"), pages.ref("b")))
                transform { page ->
                    transformed += page.ref
                    Edit(page.text + " more", "adding")
                }
                review = { _, _ ->
                    bReading.await()
                    EditDecision.Stop
                }
                onOutcome = { aStopped.complete(Unit) }
                readConcurrency = 2
                dryRun = false
            }

        transformed shouldBe listOf(pages.ref("a"))
        report.saved shouldBe 0
        report.notAttempted shouldBe 2
        report.stopReason shouldBe StopReason.POLICY
    }

    @Test
    fun `a page deleted after an edit conflict keeps the conflict`() = runTest {
        var reads = 0
        val deleting =
            object : PageService by pages {
                override suspend fun freshContents(refs: Collection<PageRef>): Map<PageRef, PageContent> =
                    if (++reads == 1) pages.freshContents(refs) else emptyMap()
            }

        val report =
            botRun(deleting, StopPolicy.NONE, null) {
                source(flowOf(pages.ref("a")))
                transform { page ->
                    pages.edit(page.ref) {
                        text = "theirs"
                        summary = "by hand"
                    }
                    Edit(page.text + " more", "adding")
                }
                dryRun = false
            }

        report.refused shouldBe 1
        pages.text("a") shouldBe "theirs"
    }

    @Test
    fun `a run on a wiki with no category namespace adds no names of its own for categories`() = runTest {
        val namespaces = NamespaceMap(NamespaceMap.CANONICAL.all.filter { it.id != Namespace.CATEGORY })
        val wiki = FakeWiki(pages, namespaces = namespaces)
        var prefixes: Set<String>? = null

        val report =
            wiki.botRun(StopPolicy.NONE) {
                source(PageSource.titles(listOf("a")), wiki)
                transform { Edit(it.text + " more", "adding") }
                prefixes = categoryPrefixes
            }

        report.pending shouldBe 1
        prefixes.orEmpty().shouldBeEmpty()
    }

    @Test
    fun `a progress with a cap of its own keeps it and a resumed page is counted on it`() = runTest {
        val directory = temporaryDirectory("kwikibot-corners")
        val progress = Progress(total = 3, sink = Buffer(), width = 200).also { it.maxEdits = 1 }
        RunState(directory).use { state ->
            state.record(PageOutcome.Unchanged(pages.ref("a")), null)

            botRun(pages, StopPolicy.NONE, null) {
                source(flowOf(pages.ref("a"), pages.ref("b")))
                transform { null }
                this.state = state
                resume = true
                maxEdits = 5
                this.progress = progress
            }
        }

        progress.maxEdits shouldBe 1
        progress.snapshot().resumed shouldBe 1
    }

    @Test
    fun `a source that fails while it is listed ahead fails the run and gives the progress no total`() =
        runTest {
            val progress = Progress(total = null, sink = Buffer(), width = 200)

            assertFailsWith<IllegalStateException> {
                botRun(pages, StopPolicy.NONE, null) {
                    source(
                        flow {
                            emit(pages.ref("a"))
                            error("the listing broke")
                        }
                    )
                    transform { null }
                    this.progress = progress
                }
            }

            progress.total shouldBe null
        }

    @Test
    fun `an empty name of an editor to leave alone matches no editor`() = runTest {
        val report =
            botRun(pages, StopPolicy.NONE, null) {
                source(flowOf(pages.ref("a")))
                transform { Edit(it.text + " more", "adding") }
                skipLastEditedBy = setOf("_")
            }

        report.pending shouldBe 1
    }
}

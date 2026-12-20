package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

/** A run that saves over a source with text, which decides from that text before it reads the wiki. */
class BotRunSourceTextTest {

    private val titles = listOf("same", "section", "skipped", "argument", "state", "wiki")

    private val pages = FakePageService(titles.associateWith { "wiki $it" })

    /** The source's text of each page: the title as the source saw it, days before the wiki. */
    private val given = titles.map { PageContent(pages.ref(it), RevisionId(1), "source $it") }

    @Test
    fun `the source's text picks the pages to read and a transform failing on it is run on the wiki's`() =
        runTest {
            val outcomes = mutableMapOf<String, PageOutcome>()

            val report =
                botRun(pages, StopPolicy.NONE, null) {
                    sourceWithText(given.asFlow())
                    transform { page ->
                        val title = page.title.text
                        if (page.text.startsWith("wiki")) return@transform Edit(page.text + "!", "marking")
                        when (title) {
                            "same" -> Edit(page.text, "nothing")
                            "section" -> Edit("== New ==", "a section", section = "new")
                            "skipped" -> skip("not this one")
                            "argument" -> throw IllegalArgumentException("bad wikitext")
                            "state" -> throw IllegalStateException("bad state")
                            else -> throw WikiError.Transport.RateLimited(null)
                        }
                    }
                    onOutcome = { outcomes[it.ref.title.text] = it }
                    dryRun = false
                }

            report.saved shouldBe 4
            report.skipped shouldBe 2
            (outcomes.getValue("same") as PageOutcome.Skipped).reason shouldBe "no change needed"
            (outcomes.getValue("skipped") as PageOutcome.Skipped).reason shouldBe "not this one"
            listOf("section", "argument", "state", "wiki").map { pages.text(it) } shouldBe
                listOf("wiki section!", "wiki argument!", "wiki state!", "wiki wiki!")
        }

    @Test
    fun `a page the source's text leaves alone is recorded as finished in the run's state`() = runTest {
        RunState(temporaryDirectory("kwikibot-source-text")).use { state ->
            botRun(pages, StopPolicy.NONE, null) {
                sourceWithText(given.take(1).asFlow())
                transform { null }
                this.state = state
                dryRun = false
            }

            state.isFinished(pages.ref("same")) shouldBe true
        }
    }

    @Test
    fun `failures retried from the state are read from the wiki and not from the source's text`() = runTest {
        val read = mutableListOf<String>()
        RunState(temporaryDirectory("kwikibot-source-text")).use { state ->
            state.record(PageOutcome.Failed(pages.ref("state"), IllegalStateException("timed out")), null)

            botRun(pages, StopPolicy.NONE, null) {
                sourceWithText(given.asFlow())
                transform { page ->
                    read += page.text
                    null
                }
                this.state = state
                retryFailures = true
            }
        }

        read shouldBe listOf("wiki state")
    }
}

package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

class BotRunLastEditTest {

    private val wiki = WikiId("testwiki")

    private val now = Instant.parse("2026-11-09T12:00:00Z")

    private fun page(title: String, user: String? = null, ago: Duration? = null) =
        PageContent(
            PageRef(wiki, Title.Local(Namespace.MAIN, title)),
            RevisionId(1),
            "text",
            timestamp = ago?.let { now - it },
            user = user,
        )

    private suspend fun outcomes(
        vararg contents: PageContent,
        block: BotRunBuilder.() -> Unit,
    ): Map<String, String> {
        val seen = mutableMapOf<String, String>()
        botRun(FakePageService(), StopPolicy.NONE, null) {
            sourceWithText(contents.asList().asFlow())
            clock =
                object : Clock {
                    override fun now(): Instant = this@BotRunLastEditTest.now
                }
            transform { Edit(it.text + "!", "test") }
            onOutcome = { outcome ->
                seen[outcome.ref.title.text] = (outcome as? PageOutcome.Skipped)?.reason ?: "edited"
            }
            block()
        }
        return seen
    }

    @Test
    fun `a page edited too recently is left alone and one edited long enough ago is not`() = runTest {
        val seen =
            outcomes(page("Fresh", "Someone", 10.minutes), page("Settled", "Someone", 2.days)) {
                skipEditedWithin = 1.hours
            }

        seen shouldBe mapOf("Fresh" to "last edited 10m ago, within 1h", "Settled" to "edited")
    }

    @Test
    fun `a page last edited by an account to skip is left alone however its name is written`() = runTest {
        val seen =
            outcomes(page("Mine", "Fena_bot", 3.days), page("Theirs", "Someone", 3.days)) {
                skipLastEditedBy = setOf("fena bot")
            }

        seen shouldBe mapOf("Mine" to "last edited by Fena bot", "Theirs" to "edited")
    }

    @Test
    fun `a revision that does not say when or by whom it was made is not left alone for that`() = runTest {
        val seen =
            outcomes(page("Unknown")) {
                skipEditedWithin = 1.hours
                skipLastEditedBy = setOf("Someone")
            }

        seen shouldBe mapOf("Unknown" to "edited")
    }

    @Test
    fun `a run without either leaves no page alone for its last edit`() = runTest {
        outcomes(page("Fresh", "Someone", Duration.ZERO)) {} shouldBe mapOf("Fresh" to "edited")
    }

    @Test
    fun `a time that is not longer than zero is refused`() {
        assertFailsWith<IllegalArgumentException> { BotRunBuilder().skipEditedWithin = Duration.ZERO }
    }
}

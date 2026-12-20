package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.source.ContentPageSource
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** What a run's settings refuse, and which version a run keeps its state under. */
class BotRunBuilderTest {

    private val wiki = FakeWiki(FakePageService())

    /** A source with text that names the release it reads. */
    private val release =
        object : ContentPageSource {
            override fun pages(wiki: Wiki): Flow<PageRef> = emptyFlow()

            override fun contents(wiki: Wiki): Flow<PageContent> = emptyFlow()

            override fun version(wiki: Wiki): String = "testwiki-current-2026-11-01"
        }

    @Test
    fun `a time to leave edited pages alone has to be longer than zero or none`() {
        val builder = BotRunBuilder()

        assertFailsWith<IllegalArgumentException> { builder.skipEditedWithin = Duration.ZERO }
            .message shouldBe "skipEditedWithin has to be longer than zero"
        builder.skipEditedWithin = 1.hours
        builder.skipEditedWithin = null
        builder.skipEditedWithin shouldBe null
    }

    @Test
    fun `a state is kept under the run's version or else its source's unless the state was given one`() {
        val plain = RunState(temporaryDirectory("kwikibot-builder"))
        val versioned = RunState(temporaryDirectory("kwikibot-builder"), "mine")
        try {
            val fromSource = BotRunBuilder().apply { source(release, wiki) }
            val own =
                BotRunBuilder().apply {
                    source(release, wiki)
                    stateVersion = "2"
                }

            fromSource.versionFor(plain) shouldBe "testwiki-current-2026-11-01"
            fromSource.versionFor(versioned) shouldBe null
            own.versionFor(versioned) shouldBe "2"
            BotRunBuilder().versionFor(plain) shouldBe null
        } finally {
            plain.close()
            versioned.close()
        }
    }
}

package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.Edit
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.botRun
import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class BotRunExclusionTest {

    @Test
    fun `a page that asked bots to stay away is skipped and not transformed`() = runTest {
        val pages =
            FakePageService(
                "volcano" to "{{nobots}}\n==English==",
                "mountain" to "==English==",
            )
        var transformed = 0

        val seen = mutableListOf<PageOutcome>()

        botRun(pages, StopPolicy.NONE, null) {
            source(flowOf(pages.ref("volcano"), pages.ref("mountain")))
            exclusionPolicy = BotPolicy("FenaBot")
            dryRun = false
            transform { content ->
                transformed++
                Edit(content.text + "\n<!-- seen -->", "test")
            }
            onOutcome = { seen += it }
        }

        transformed shouldBe 1
        pages.text("volcano") shouldBe "{{nobots}}\n==English=="

        val skipped = seen.filterIsInstance<PageOutcome.Skipped>().single()
        skipped.reason shouldContain "nobots"
    }

    @Test
    fun `without a policy nothing is excluded which is why a bot sets one`() = runTest {
        val pages = FakePageService("volcano" to "{{nobots}}\n==English==")

        val report =
            botRun(pages, StopPolicy.NONE, null) {
                source(flowOf(pages.ref("volcano")))
                dryRun = false
                transform { Edit(it.text + "!", "test") }
            }

        report.saved shouldBe 1
    }
}

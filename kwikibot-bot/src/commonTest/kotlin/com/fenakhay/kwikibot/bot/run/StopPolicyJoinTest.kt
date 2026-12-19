package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.client.service.UserService
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeUserService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** Stops joined into one policy: what is asked of the wiki more than once is asked once. */
class StopPolicyJoinTest {

    private class CountingPages(private val delegate: PageService) : PageService by delegate {
        var freshReads: Int = 0
            private set

        override suspend fun freshContents(refs: Collection<PageRef>): Map<PageRef, PageContent> {
            freshReads++
            return delegate.freshContents(refs)
        }
    }

    private class CountingUsers(private val delegate: UserService) : UserService by delegate {
        var asked: Int = 0
            private set

        override suspend fun hasNewMessages(): Boolean {
            asked++
            return delegate.hasNewMessages()
        }
    }

    private val pages =
        CountingPages(
            FakePageService(
                "User:Bot/Stop" to "false",
                "User:Other/Stop" to "false",
                "User:Stopped/Stop" to "true",
            )
        )
    private val users = CountingUsers(FakeUserService())
    private val wiki = FakeWiki(pages, users = users)

    @Test
    fun `a stop the run starts with and the flags name again is asked of the wiki once`() = runTest {
        val [options, _] = CommonOptions.parse(listOf("--stop-page", "User:Bot/Stop", "--stop-on-message"))
        val builder = BotRunBuilder().apply { stopPolicy = options.stopPolicy(wiki) }

        options.applyTo(builder, wiki)

        builder.stopPolicy.mayContinue() shouldBe true
        pages.freshReads shouldBe 1
        users.asked shouldBe 1
    }

    @Test
    fun `two stop pages are both read and a stop of the bot's own is asked each time it is given`() =
        runTest {
            var asked = 0
            val own = StopPolicy {
                asked++
                true
            }
            val both =
                StopPolicy.allOf(wiki.stopPage("User:Bot/Stop"), own, wiki.stopPage("User:Other/Stop"), own)

            both.mayContinue() shouldBe true
            pages.freshReads shouldBe 2
            asked shouldBe 2
        }

    @Test
    fun `the first stop to say so decides and the ones after it are not asked`() = runTest {
        var asked = 0
        val own = StopPolicy {
            asked++
            true
        }
        val stopped = StopPolicy.allOf(wiki.stopPage("User:Stopped/Stop"), own, wiki.stopOnMessages())

        stopped.mayContinue() shouldBe false
        asked shouldBe 0
        users.asked shouldBe 0
    }
}

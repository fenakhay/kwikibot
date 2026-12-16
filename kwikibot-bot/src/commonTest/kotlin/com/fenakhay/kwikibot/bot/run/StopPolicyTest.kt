package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeUserService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

class StopPolicyTest {
    private val pages =
        FakePageService(
            "volcano" to "==English==",
            "vulcan" to "#REDIRECT [[volcano]]",
            "geyser" to "==English==",
        )

    private fun content(title: String, text: String, redirectTo: String? = null) =
        PageContent(
            pages.ref(title),
            RevisionId(1),
            text,
            redirectTarget = redirectTo?.let { pages.ref(it).title },
        )

    @Test
    fun `a stop page halts the run unless it says false`() = runTest {
        val stopPage = FakePageService("Stop" to "false")

        val running = StopPolicy.page(stopPage, stopPage.ref("Stop"))
        running.mayContinue() shouldBe true

        val halted = FakePageService("Stop" to "")
        StopPolicy.page(halted, halted.ref("Stop")).mayContinue() shouldBe false
    }

    @Test
    fun `a talk page message halts the run and reading it lets the run go on`() = runTest {
        val users = FakeUserService()
        val policy = StopPolicy.newMessages(users)

        policy.mayContinue() shouldBe true
        users.newMessages = true
        policy.mayContinue() shouldBe false
        users.newMessages = false
        policy.mayContinue() shouldBe true
        FakeWiki(FakePageService(), users = FakeUserService(newMessages = true))
            .stopOnMessages()
            .mayContinue() shouldBe false
    }

    @Test
    fun `a stop page that does not exist halts the run`() = runTest {
        val empty = FakePageService()

        StopPolicy.page(empty, empty.ref("Stop")).mayContinue() shouldBe false
    }
}

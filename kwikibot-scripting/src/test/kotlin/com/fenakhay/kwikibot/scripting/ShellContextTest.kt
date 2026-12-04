package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** The helpers every shell line has in scope. */
class ShellContextTest {

    private val context =
        ShellContext(
            FakeWiki(FakePageService("Volcano" to "{{IPA|en}} lava", "Lava" to "hot")),
            CommonOptions(),
            BotConfig.parse("[bot]\nname = \"TestBot\"\ncontact = \"https://example.org/TestBot\"\n"),
        )

    @Test
    fun `pages are read and parsed and a missing one says so`() {
        context.text("Volcano") shouldBe "{{IPA|en}} lava"
        context.parse(context.text("Volcano")).templates().size shouldBe 1
        context.page("Nothing") shouldBe null
        assertFailsWith<IllegalStateException> { context.text("Nothing") }.message shouldContain "Nothing"
        context.list("page:Lava").map { it.title.text } shouldBe listOf("Lava")
        context.diff("a", "b") shouldContain "+b"
    }
}

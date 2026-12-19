package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

/** The checks an edit must pass when a run is asked to make them, and only then. */
class EditGuardsTest {

    private val page = "Lava is hot. [[Category:Rocks]] {{IPA|en}} More text to keep the page long enough."

    @Test
    fun `each guard stops the edit it is for and lets the rest through`() {
        EditGuards(blanking = true).check(page, " ")?.guard shouldBe "blanking"
        EditGuards(shrink = 0.3).check(page, page.take(20))?.guard shouldBe "shrink"
        EditGuards(shrink = 0.3).check(page, page.drop(10)) shouldBe null
        EditGuards(categories = true)
            .check(page, page.replace("[[Category:Rocks]]", ""))
            ?.message shouldContain "Rocks"
        EditGuards(categories = true).check(page, page.replace("Rocks]]", "Rocks|Lava]]")) shouldBe null
        EditGuards(balance = true).check(page, page.replace("{{IPA|en}}", "{{IPA|en"))?.guard shouldBe
            "balance"
        EditGuards.NONE.check(page, "") shouldBe null
        EditGuards.NONE.active shouldBe false
    }

    @Test
    fun `guards are named on the command line and in kwikibot toml`() {
        EditGuards.parse("all") shouldBe EditGuards.ALL
        EditGuards.parse("shrink=0.2, categories") shouldBe EditGuards(shrink = 0.2, categories = true)
        assertFailsWith<IllegalArgumentException> { EditGuards.parse("nonsense") }
        assertFailsWith<IllegalArgumentException> { EditGuards.parse("shrink=2") }
        CommonOptions.parse(listOf("--guard", "blanking")).first.guards shouldBe EditGuards(blanking = true)
        CommonOptions.parse(emptyList()).first.guards shouldBe null

        val config =
            BotConfig.parse(
                "[bot]\nname = \"B\"\ncontact = \"https://example.org\"\n[run]\nguards = \"all\"\n"
            )
        val builder = BotRunBuilder()
        config.applyTo(builder)
        builder.guards shouldBe EditGuards.ALL
        val chosen = BotRunBuilder().apply { guards = EditGuards(blanking = true) }
        config.applyTo(chosen)
        chosen.guards shouldBe EditGuards(blanking = true)
    }

    @Test
    fun `an edit's own guards take the place of the run's either way`() = runTest {
        val pages = FakePageService("a" to page, "b" to page, "c" to page)

        val report =
            botRun(pages, StopPolicy.NONE, null) {
                source(listOf(pages.ref("a"), pages.ref("b"), pages.ref("c")).asFlow())
                transform { content ->
                    when (content.ref) {
                        pages.ref("a") -> Edit("{{auto cat}}", "replace", guards = EditGuards.NONE)
                        pages.ref("b") -> Edit("{{auto cat}}", "replace")
                        else -> Edit(page.replace("[[Category:Rocks]]", ""), "drop", guards = EditGuards.ALL)
                    }
                }
                guards = EditGuards(blanking = true)
                dryRun = false
            }

        report.saved shouldBe 2
        report.failed shouldBe 1
        pages.text("a") shouldBe "{{auto cat}}"
        pages.text("c") shouldBe page
        report.problems.single().ref shouldBe pages.ref("c")
    }

    @Test
    fun `a run fails a page a guard stops even in a dry run and saves the rest`() = runTest {
        val pages = FakePageService("a" to page, "b" to page)

        val report =
            botRun(pages, StopPolicy.NONE, null) {
                source(listOf(pages.ref("a"), pages.ref("b")).asFlow())
                transform { content ->
                    if (content.ref == pages.ref("a")) Edit("", "blank") else Edit(content.text + " x", "add")
                }
                guards = EditGuards.ALL
                dryRun = false
            }

        report.saved shouldBe 1
        report.failed shouldBe 1
        report.problems
            .single()
            .shouldBeInstanceOf<PageOutcome.Failed>()
            .error
            .shouldBeInstanceOf<GuardTripped>()
        pages.text("a") shouldBe page

        val dry =
            botRun(pages, StopPolicy.NONE, null) {
                source(listOf(pages.ref("a")).asFlow())
                transform { Edit("", "blank") }
                guards = EditGuards(blanking = true)
            }
        dry.failed shouldBe 1
        dry.pending shouldBe 0
    }
}

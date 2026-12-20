package com.fenakhay.kwikibot.bot.render

import com.fenakhay.kwikibot.client.service.ParseProperty
import com.fenakhay.kwikibot.client.service.RenderRequest
import com.fenakhay.kwikibot.client.service.RenderService
import com.fenakhay.kwikibot.client.service.TemplateSandbox
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.render.LimitReport
import com.fenakhay.kwikibot.model.render.ParsedPage
import com.fenakhay.kwikibot.model.render.RenderedSection
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.test.runTest

/** Renders that come back without HTML or with a time for Lua, errors with no words, and long diffs. */
class RenderComparisonEdgesTest {

    private val pages = FakePageService("Lava" to "{{t|lava}}")

    /** A renderer that gives no HTML and says how long Lua took each way. */
    private val renderer =
        object : RenderService {
            override suspend fun parse(request: RenderRequest): ParsedPage {
                val time = if (request.sandbox == null) "0.005" else "0.007"
                return ParsedPage(
                    limitReport = LimitReport(mapOf("scribunto-limitreport-timeusage" to listOf(time)))
                )
            }

            override suspend fun sections(page: PageRef): List<RenderedSection> = error("unused")

            override suspend fun render(page: PageRef): String = error("unused")

            override suspend fun renderText(wikitext: String, context: PageRef): String = error("unused")

            override suspend fun resolve(page: PageRef, properties: Set<ParseProperty>): ParsedPage =
                error("unused")

            override suspend fun resolveText(
                wikitext: String,
                context: PageRef,
                properties: Set<ParseProperty>,
            ): ParsedPage = error("unused")
        }

    @Test
    fun `a render with no HTML is no change and its Lua time is kept both ways`() = runTest {
        val wiki = FakeWiki(pages, renderer = renderer)

        val found =
            RenderComparison(wiki, TemplateSandbox(prefixes = listOf("User:Me/sandbox")))
                .compare(pages.ref("Lava"))
                .shouldNotBeNull()

        found.diff shouldBe ""
        found.errorsAdded.shouldBeEmpty()
        found.luaTimeBefore shouldBe 5.milliseconds
        found.luaTimeAfter shouldBe 7.milliseconds
    }

    @Test
    fun `an error with no words in it is not an error and no HTML has none`() {
        RenderComparison.errors("""<p><strong class="error"> <span></span> </strong></p>""").shouldBeEmpty()
        RenderComparison.errors(null).shouldBeEmpty()
    }

    @Test
    fun `a diff longer than a report shows is cut and says how much is left out`() {
        val before = (1..300).joinToString("") { "<p>old $it</p>" }
        val after = (1..300).joinToString("") { "<p>new $it</p>" }

        val diff = RenderComparison.htmlDiff(before, after, "Lava").lines()

        diff.size shouldBe 201
        diff.last() shouldEndWith "more lines)"
    }
}

package com.fenakhay.kwikibot.bot.render

import com.fenakhay.kwikibot.bot.run.ReportFormat
import com.fenakhay.kwikibot.client.service.ParseProperty
import com.fenakhay.kwikibot.client.service.RenderRequest
import com.fenakhay.kwikibot.client.service.RenderService
import com.fenakhay.kwikibot.client.service.TemplateSandbox
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.render.ParsedPage
import com.fenakhay.kwikibot.model.render.RenderedSection
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceInfo
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

/** Rendering pages with sandboxed modules and without, and what is said about the difference. */
class RenderComparisonTest {

    private val pages = FakePageService("Lava" to "{{t|lava}}", "Rock" to "{{t|rock}}")

    /** A renderer whose sandboxed module breaks Lava and moves Rock to another category. */
    private inner class Renderer : RenderService {
        val requests = mutableListOf<RenderRequest>()

        override suspend fun parse(request: RenderRequest): ParsedPage {
            requests += request
            val sandboxed = request.sandbox != null
            val lava = request.text == "{{t|lava}}"
            val html =
                when {
                    sandboxed && lava ->
                        "<p><strong class=\"error\"><span class=\"scribunto-error\">Lua error: boom</span></strong></p><!-- NewPP 1 -->"
                    lava -> "<p>lava</p><!-- NewPP 2 -->"
                    else -> "<p>rock</p>"
                }
            val category = if (sandboxed && !lava) "Igneous" else "Rocks"
            return ParsedPage(
                html = html,
                categories = listOf(pages.ref(category, Namespace.CATEGORY)),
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

    private val renderer = Renderer()
    private val namespaces =
        NamespaceMap(NamespaceMap.CANONICAL.all + NamespaceInfo(Namespace(828), "Module", "Module"))
    private val wiki = FakeWiki(pages, namespaces = namespaces, renderer = renderer)
    private val sandbox = TemplateSandbox(prefixes = listOf("User:Me/sandbox"))

    @Test
    fun `each page is rendered fresh both ways and its errors and categories compared`() = runTest {
        val found =
            RenderComparison(wiki, sandbox)
                .compare(flowOf(pages.ref("Lava"), pages.ref("Rock"), pages.ref("Absent")))
                .toList()

        found.size shouldBe 2
        val [lava, rock] = found
        lava.broken shouldBe true
        lava.errorsAdded shouldBe listOf("Lua error: boom")
        lava.diff shouldContain "+<span class=\"scribunto-error\">"
        lava.diff shouldNotContain "NewPP"
        rock.broken shouldBe false
        rock.categoriesAdded shouldBe listOf("Igneous")
        rock.categoriesRemoved shouldBe listOf("Rocks")
        rock.diff shouldBe ""
        renderer.requests.all { it.text != null && it.page == null } shouldBe true
        renderer.requests.count { it.sandbox == sandbox } shouldBe 2
    }

    @Test
    fun `the report leads with the pages a module breaks and escapes what the wiki sent`() = runTest {
        val found =
            RenderComparison(wiki, sandbox).compare(flowOf(pages.ref("Lava"), pages.ref("Rock"))).toList()

        val markdown = renderReport(found, 2, ReportFormat.MARKDOWN)
        markdown shouldContain "Compared 2 pages: 2 render differently, 1 get new errors"
        markdown shouldContain "## New errors"
        val wikitext = renderReport(found, 2, ReportFormat.WIKITEXT)
        wikitext shouldContain "<syntaxhighlight lang=\"diff\">"
        wikitext shouldContain "Categories added: <nowiki>Igneous</nowiki>"
        renderReport(found, 2, ReportFormat.HTML) shouldContain "&lt;span class="
    }

    @Test
    fun `several modules are saved as copies under one prefix and Lua as Lua`() = runTest {
        RenderComparison.upload(
            wiki,
            "User:Me/kwikibot-sandbox",
            mapOf(
                Title.Local(Namespace(828), "links") to "return {}",
                Title.Local(Namespace.TEMPLATE, "t") to "{{{1}}}",
            ),
        )

        pages.edits.map { it.first.title.text } shouldBe
            listOf("Me/kwikibot-sandbox/Module:links", "Me/kwikibot-sandbox/Template:t")
        pages.edits.map { it.second.text } shouldBe listOf("return {}", "{{{1}}}")
        pages.edits.map { it.second.contentModel } shouldBe listOf("Scribunto", null)
    }
}

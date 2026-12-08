package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/** What `kwikibot compare-render` refuses, renders, saves and reports. */
class CompareRenderTest {

    private val directory = temporaryDirectory("kwikibot-compare")
    private val wiki =
        MockWiki(
            pages = mapOf("Lava" to "{{t|lava}}", "Rock" to "{{t|rock}}"),
            answers = ::answer,
        )

    private val parses: List<Map<String, String>>
        get() = wiki.requests.map { it.parameters }.filter { it["action"] == "parse" }

    private val edits: List<Map<String, String>>
        get() = wiki.requests.map { it.parameters }.filter { it["action"] == "edit" }

    private suspend fun kwikibot(vararg argv: String) =
        kwikibot(CliEnvironment(searchPath = { emptyList() }, engine = wiki.engine))
            .test(
                listOf(*argv, "--contact", "https://example.org/me", "--lang", "en", "--family", "wiktionary")
            )

    private suspend fun loggedIn(vararg argv: String) =
        kwikibot(*argv, "--account", "Bot", "--bot-name", "task", "--password", "secret")

    private fun file(name: String): Path =
        Path(directory, name).also { path ->
            SystemFileSystem.sink(path).buffered().use { it.writeString("return {}") }
        }

    private fun Path.readText(): String = SystemFileSystem.source(this).buffered().use { it.readString() }

    /**
     * The wiki's answers beyond the pages: a site with templates, modules and an interwiki prefix, the pages
     * that transclude a module, and renders in which a sandbox breaks Lava and moves Rock to another
     * category. A save under a prefix with `refuse` in it is answered with a captcha.
     */
    private fun answer(parameters: Map<String, String>): String? =
        when {
            parameters["meta"] == "siteinfo" -> SITE_INFO
            parameters["meta"] == "tokens" && parameters["type"] != "login" ->
                """{"query":{"tokens":{"csrftoken":"csrf+\\"}}}"""
            parameters["list"] == "embeddedin" ->
                """{"query":{"embeddedin":[{"pageid":1,"ns":0,"title":"Lava"},
                {"pageid":2,"ns":0,"title":"Rock"}]}}"""
            parameters["action"] == "parse" -> render(parameters)
            parameters["action"] == "edit" && "refuse" in parameters["title"].orEmpty() ->
                """{"edit":{"result":"Failure","captcha":{"type":"image","id":"123","url":"/c"}}}"""
            parameters["action"] == "edit" ->
                """{"edit":{"result":"Success","pageid":5,"title":"${parameters["title"]}","oldrevid":0,
                "newrevid":10,"newtimestamp":"2026-11-07T00:00:00Z"}}"""
            else -> null
        }

    private fun render(parameters: Map<String, String>): String {
        val sandboxed = "templatesandboxprefix" in parameters || "templatesandboxtitle" in parameters
        val lava = parameters["text"] == "{{t|lava}}"
        val html =
            when {
                sandboxed && lava -> """<p><strong class=\"error\">Lua error: boom</strong></p>"""
                lava -> "<p>lava</p>"
                else -> "<p>rock</p>"
            }
        val category = if (sandboxed && !lava) "Igneous" else "Rocks"
        return """{"parse":{"text":"$html","categories":[{"sortkey":"","category":"$category"}]}}"""
    }

    @Test
    fun `nothing to try and several files without leave to save them are refused`() = runTest {
        kwikibot("compare-render").stderr shouldContain "--prefix or --module"

        val a = file("a.lua")
        val b = file("b.lua")
        val result = kwikibot("compare-render", "--module", "Module:A=$a", "--module", "Module:B=$b")

        result.statusCode shouldBe 1
        result.stderr shouldContain "pass --save"
        wiki.requests.none {
            it.parameters["action"] == "edit" || it.parameters["action"] == "parse"
        } shouldBe true
        kwikibot("compare-render", "--module", "Module:a").stderr shouldContain "PAGE=FILE"
        kwikibot("compare-render", "--module", "=$a").stderr shouldContain "PAGE=FILE"
    }

    @Test
    fun `one module is tried on the pages that use it and a new error fails the run after the report`() =
        runTest {
            val links = file("links.lua")
            val report = Path(directory, "report.md")

            val result = kwikibot("compare-render", "--module", "Module:Links=$links", "--report", "$report")

            result.statusCode shouldBe 1
            result.stdout shouldContain "new error on Lava: Lua error: boom"
            result.stdout shouldContain
                "Compared 2 pages: 2 render differently, 1 get new errors, 0 lose errors, " +
                    "1 change categories."
            result.stdout shouldContain "wrote $report"
            report.readText() shouldContain "## New errors"
            wiki.requests.single { it.parameters["list"] == "embeddedin" }.parameters["eititle"] shouldBe
                "Module:Links"
            val sandboxed = parses.filter { "templatesandboxtitle" in it }
            sandboxed.size shouldBe 2
            sandboxed.map { it["templatesandboxtitle"] }.toSet() shouldBe setOf("Module:Links")
            sandboxed.map { it["templatesandboxcontentmodel"] }.toSet() shouldBe setOf("Scribunto")
            sandboxed.map { it["templatesandboxtext"] }.toSet() shouldBe setOf("return {}")
            edits.shouldBeEmpty()
        }

    @Test
    fun `a template is tried as wikitext on the pages named and as many as the limit allows`() = runTest {
        val template = file("t.wiki")

        val result =
            kwikibot(
                "compare-render",
                "--module",
                "Template:T=$template",
                "--pages",
                "page:Rock",
                "--limit",
                "1",
            )

        result.statusCode shouldBe 0
        result.stdout shouldContain "Compared 1 pages: 1 render differently, 0 get new errors"
        val sandboxed = parses.single { "templatesandboxtitle" in it }
        sandboxed["templatesandboxtitle"] shouldBe "Template:T"
        sandboxed["templatesandboxcontentmodel"] shouldBe null
    }

    @Test
    fun `prefixes alone render the pages named and write the report asked for`() = runTest {
        val report = Path(directory, "report.html")

        kwikibot("compare-render", "--prefix", "User:Me/sandbox").stderr shouldContain
            "name the pages to render"
        parses.shouldBeEmpty()
        val result =
            kwikibot(
                "compare-render",
                "--prefix",
                "User:Me/sandbox",
                "--pages",
                "page:Rock",
                "--report",
                "$report",
            )

        result.statusCode shouldBe 0
        report.readText() shouldContain "Igneous"
        parses.single { "templatesandboxprefix" in it }["templatesandboxprefix"] shouldBe "User:Me/sandbox"
    }

    @Test
    fun `pages that cannot be named and reports that cannot be written are refused`() = runTest {
        val unknown = kwikibot("compare-render", "--prefix", "User:Me/sandbox", "--pages", "bogus:Rock")
        unknown.statusCode shouldBe 1
        unknown.stderr shouldContain "unknown page source 'bogus'"

        val text = Path(directory, "report.csv")
        val report =
            kwikibot(
                "compare-render",
                "--prefix",
                "User:Me/sandbox",
                "--pages",
                "page:Rock",
                "--report",
                "$text",
            )
        report.statusCode shouldBe 1
        report.stderr shouldContain "--report needs a name ending in .md, .wiki or .html"
        SystemFileSystem.exists(text) shouldBe false
    }

    @Test
    fun `a module file that cannot be read or a page on another wiki is refused`() = runTest {
        val absent = Path(directory, "absent.lua")
        kwikibot("compare-render", "--module", "Module:A=$absent").stderr shouldContain "cannot read $absent"

        val elsewhere = kwikibot("compare-render", "--module", "w:Module:A=${file("a.lua")}")
        elsewhere.statusCode shouldBe 1
        elsewhere.stderr shouldContain "w:Module:A is not a page on this wiki"
        parses.shouldBeEmpty()
    }

    @Test
    fun `several modules are saved as copies by a logged-in account and tried together`() = runTest {
        val a = file("a.lua")
        val b = file("b.lua")
        val anonymous =
            kwikibot("compare-render", "--module", "Module:A=$a", "--module", "Module:B=$b", "--save")
        anonymous.statusCode shouldBe 1
        anonymous.stderr shouldContain "log in to save the copies"
        edits.shouldBeEmpty()

        val result =
            loggedIn("compare-render", "--module", "Module:A=$a", "--module", "Module:B=$b", "--save")

        result.stdout shouldContain "saved 2 copies under User:Bot/kwikibot-sandbox"
        edits.map { it["title"] } shouldBe
            listOf("User:Bot/kwikibot-sandbox/Module:A", "User:Bot/kwikibot-sandbox/Module:B")
        edits.map { it["text"] }.toSet() shouldBe setOf("return {}")
        parses.filter { "templatesandboxprefix" in it }.map { it["templatesandboxprefix"] }.toSet() shouldBe
            setOf("User:Bot/kwikibot-sandbox")
        wiki.requests.single { it.parameters["list"] == "embeddedin" }.parameters["eititle"] shouldBe
            "Module:A"
    }

    @Test
    fun `copies the wiki will not save stop the comparison before anything is rendered`() = runTest {
        val a = file("a.lua")
        val b = file("b.lua")

        val result =
            loggedIn(
                "compare-render",
                "--module",
                "Module:A=$a",
                "--module",
                "Module:B=$b",
                "--save",
                "--upload-to",
                "User:Bot/refuse",
            )

        result.statusCode shouldBe 1
        result.stderr shouldContain "the wiki would not save a copy under User:Bot/refuse"
        edits.map { it["title"] } shouldBe listOf("User:Bot/refuse/Module:A", "User:Bot/refuse/Module:B")
        parses.shouldBeEmpty()
    }

    private companion object {
        val SITE_INFO =
            """
            {"query":{
              "general":{"wikiid":"testwiki","sitename":"Test Wiki","lang":"en",
                         "server":"//test.example.org","articlepath":"/wiki/${'$'}1",
                         "mainpage":"Main Page","generator":"MediaWiki 1.47.0"},
              "namespaces":{"0":{"id":0,"name":"","case":"first-letter"},
                            "2":{"id":2,"name":"User","canonical":"User","case":"first-letter"},
                            "10":{"id":10,"name":"Template","canonical":"Template","case":"first-letter"},
                            "14":{"id":14,"name":"Category","canonical":"Category","case":"first-letter"},
                            "828":{"id":828,"name":"Module","canonical":"Module","case":"first-letter"}},
              "interwikimap":[{"prefix":"w","url":"https://en.wikipedia.org/wiki/${'$'}1"}]}}
            """
                .trimIndent()
    }
}

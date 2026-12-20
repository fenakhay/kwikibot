package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.InterwikiMap
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.protocol.SiteInfo
import com.fenakhay.kwikibot.testkit.MockTransport
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest

/**
 * What a wiki handle does by itself, whoever implements it: resolving titles, and the answers an
 * implementation that keeps nothing gives about how the wiki parses.
 */
class WikiTest {

    private val parserInfo =
        """{"query":{"extensiontags":["<ref>","<poem>"],"general":{"langconversion":false}}}"""

    private fun info(articlePath: String = "/wiki/$1") =
        SiteInfo(
            id = WikiId("testwiki"),
            siteName = "Test Wiki",
            language = LangCode("en"),
            server = "test.example.org",
            articlePath = articlePath,
            mainPage = "Main Page",
            generator = "MediaWiki 1.47.0",
            namespaces = NamespaceMap.CANONICAL,
            interwiki = InterwikiMap(listOf("w")),
        )

    private fun wiki(
        transport: MockTransport = MockTransport { MockTransport.json(parserInfo) },
        articlePath: String = "/wiki/$1",
    ): Wiki = Wiki(transport, info(articlePath), Identity(name = "TestBot", id = 1))

    /** A wiki that overrides nothing the interface answers by itself. */
    private fun plain(transport: MockTransport): Wiki {
        val real = wiki(transport)
        return object : Wiki by real {
            override suspend fun parseOptions() = super<Wiki>.parseOptions()

            override suspend fun titleRules() = super<Wiki>.titleRules()

            override suspend fun pace(action: String, spacing: Duration) = super<Wiki>.pace(action, spacing)
        }
    }

    @Test
    fun `a wiki made around a transport is the wiki and the account it was told it is`() {
        val wiki = wiki()

        wiki.id shouldBe WikiId("testwiki")
        wiki.identity.name shouldBe "TestBot"
        wiki.toString() shouldBe "Wiki(testwiki as TestBot)"
    }

    @Test
    fun `a title on this wiki becomes a reference to its page`() {
        val wiki = wiki()

        wiki.ref("Talk:Lava") shouldBe PageRef(wiki.id, Title.Local(Namespace.TALK, "Lava"))
        wiki.ref("lava", Namespace.TEMPLATE).title.namespace shouldBe Namespace.TEMPLATE
        wiki.ref(Title.Local(Namespace.HELP, "Lava")) shouldBe
            PageRef(wiki.id, Title.Local(Namespace.HELP, "Lava"))
    }

    @Test
    fun `a title on another project or one no wiki accepts is refused by name`() {
        val wiki = wiki()

        assertFailsWith<WikiError.Page.OffWiki> { wiki.ref("w:Lava") }.title shouldBe
            Title.Interwiki("w", "Lava")
        assertFailsWith<WikiError.Page.BadTitle> { wiki.ref("La[va") }.title.raw shouldBe "La[va"
    }

    @Test
    fun `a wiki that keeps nothing asks how it parses each time it is asked`() = runTest {
        val transport = MockTransport { MockTransport.json(parserInfo) }
        val wiki = plain(transport)

        wiki.parseOptions().extensionTags shouldBe setOf("ref", "poem")
        wiki.titleRules().key("lava") shouldBe "Lava"

        transport.requests.size shouldBe 2
    }

    @Test
    fun `a wiki that sends no requests takes a pace and does nothing with it`() = runTest {
        val transport = MockTransport { MockTransport.json(parserInfo) }

        plain(transport).pace("edit", 10.seconds)

        transport.requests shouldBe emptyList()
    }

    @Test
    fun `a wiki with no article path is linked to through its index script`() {
        val wiki = wiki(articlePath = "")

        wiki.urlOf(wiki.ref("Lava flow")) shouldBe "https://test.example.org/index.php?title=Lava_flow"
    }

    @Test
    fun `a wiki made around a transport reads an old revision with the wiki's own redirect word`() = runTest {
        val transport = MockTransport { request ->
            if (request.params["meta"] == "siteinfo") {
                MockTransport.json(
                    """{"query":{"magicwords":[{"name":"redirect",""" +
                        """"aliases":["#WEITERLEITUNG","#REDIRECT"]}]}}"""
                )
            } else {
                MockTransport.json(
                    """{"query":{"pages":[{"pageid":1,"ns":0,"title":"Lava","revisions":[
                       {"revid":42,"timestamp":"2026-08-01T00:00:00Z",
                       "slots":{"main":{"content":"#WEITERLEITUNG [[Vulkan]]"}}}]}]}}"""
                )
            }
        }

        val content = wiki(transport).revisions.contentAt(RevisionId(42))

        content?.redirectTarget shouldBe Title.Local(Namespace.MAIN, "Vulkan")
    }
}

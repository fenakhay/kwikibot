package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.client.service.PurgeStatus
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.edit.Protection
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.wikitext.ParseOptions
import com.fenakhay.kwikibot.wikitext.TitleRules
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

class FakeWikiTest {

    @Test
    fun `a page seeded in lower case is reachable through the wiki's own ref`() = runTest {
        val wiki = FakeWiki("volcano" to "==English==")

        wiki.pages.content(wiki.ref("volcano"))?.text shouldBe "==English=="
        wiki.pages.exists(wiki.ref("volcano")) shouldBe true
        wiki.pages.exists(wiki.ref("Nope")) shouldBe false
        wiki.pages.content(wiki.ref("Nope")).shouldBeNull()
    }

    @Test
    fun `the fake capitalises a title the way a wiki does`() = runTest {
        val pages = FakePageService("volcano" to "==English==")

        pages.text("Volcano") shouldBe "==English=="
        pages.text("volcano") shouldBe "==English=="
        pages.exists(pages.ref("Volcano")) shouldBe true
    }

    @Test
    fun `the services the fake does not implement throw naming what was called`() {
        val wiki = FakeWiki("volcano" to "x")

        val services: List<Pair<String, () -> Any>> =
            listOf(
                "lists" to { wiki.lists },
                "revisions" to { wiki.revisions },
                "users" to { wiki.users },
                "logs" to { wiki.logs },
                "files" to { wiki.files },
                "extensions" to { wiki.extensions },
                "proofread" to { wiki.proofread },
                "renderer" to { wiki.renderer },
                "meta" to { wiki.meta },
            )

        for ([name, read] in services) {
            assertFailsWith<NotImplementedError> { read() }.message.orEmpty() shouldContain name
        }
    }

    @Test
    fun `the transport refuses so a test cannot reach the network through the fake`() = runTest {
        val wiki = FakeWiki("volcano" to "x")

        val error =
            assertFailsWith<NotImplementedError> {
                wiki.transport.call(ApiRequest.of("query", "meta" to "siteinfo"))
            }

        error.message.orEmpty() shouldContain "query"
        wiki.transport.endpoint.server shouldBe "test.example.org"
    }

    @Test
    fun `paramInfo is real since it needs no network of its own`() {
        val wiki = FakeWiki("volcano" to "x")

        wiki.paramInfo.toString().isNotEmpty() shouldBe true
        wiki.tokens.toString().isNotEmpty() shouldBe true
    }

    @Test
    fun `the fake identifies as a logged-in bot not as an anonymous reader`() {
        val wiki = FakeWiki("volcano" to "x")

        wiki.identity.id shouldBe 1L
        wiki.identity.groups.contains("bot") shouldBe true
        wiki.info.siteName shouldBe "Test Wiki"
        wiki.info.language shouldBe LangCode("en")
    }

    @Test
    fun `an edit changes the page and is recorded with the builder that made it`() = runTest {
        val pages = FakePageService("volcano" to "==English==")

        val outcome = pages.edit(pages.ref("volcano")) { text = "==French==" }

        outcome.shouldBeInstanceOf<EditOutcome.Saved>()
        pages.text("volcano") shouldBe "==French=="
        pages.edits.single().second.text shouldBe "==French=="
    }

    @Test
    fun `an edit that writes back the same text is a no-op as it is on a wiki`() = runTest {
        val pages = FakePageService("volcano" to "==English==")

        pages.edit(pages.ref("volcano")) { text = "==English==" }.shouldBeInstanceOf<EditOutcome.NoChange>()
        pages.edits.isEmpty() shouldBe true
    }

    @Test
    fun `an injected refusal comes back instead of the edit`() = runTest {
        val pages =
            FakePageService(
                texts = mapOf("volcano" to "x"),
                refuse = { EditOutcome.Protected(it, detail = "the page is protected", level = "sysop") },
            )

        pages
            .edit(pages.ref("volcano")) { text = "y" }
            .shouldBeInstanceOf<EditOutcome.Protected>()
            .level shouldBe "sysop"
        pages.text("volcano") shouldBe "x"
    }

    @Test
    fun `an injected failure is thrown so a bot's error path can be tested`() = runTest {
        val pages =
            FakePageService(
                texts = mapOf("volcano" to "x"),
                failWith = { WikiError.Auth.NotLoggedIn("editing") },
            )

        assertFailsWith<WikiError.Auth.NotLoggedIn> {
            pages.edit(pages.ref("volcano")) { text = "y" }
        }
    }

    @Test
    fun `a rollback puts back the text the page started with`() = runTest {
        val pages = FakePageService("volcano" to "==English==")
        pages.edit(pages.ref("volcano")) { text = "vandalism" }

        pages.rollback(pages.ref("volcano"), user = "Vandal").shouldBeInstanceOf<EditOutcome.Saved>()

        pages.text("volcano") shouldBe "==English=="
    }

    @Test
    fun `rolling back an unedited page changes nothing`() = runTest {
        val pages = FakePageService("volcano" to "==English==")

        pages.rollback(pages.ref("volcano"), user = "Nobody").shouldBeInstanceOf<EditOutcome.NoChange>()
    }

    @Test
    fun `rolling back a page the fake never held is a no-op not a crash`() = runTest {
        val pages = FakePageService("volcano" to "x")

        pages.rollback(pages.ref("Unknown"), user = "Nobody").shouldBeInstanceOf<EditOutcome.NoChange>()
    }

    @Test
    fun `undo reverts the same way a rollback does there being no history to undo`() = runTest {
        val pages = FakePageService("volcano" to "==English==")
        pages.edit(pages.ref("volcano")) { text = "vandalism" }

        pages.undo(pages.ref("volcano"), RevisionId(2))

        pages.text("volcano") shouldBe "==English=="
    }

    @Test
    fun `a move carries the text to the new title and leaves nothing behind`() = runTest {
        val pages = FakePageService("volcano" to "==English==")

        val moved = pages.move(pages.ref("volcano"), pages.ref("Vulcan"))

        moved.title.text shouldBe "Vulcan"
        pages.text("Vulcan") shouldBe "==English=="
        pages.text("volcano").shouldBeNull()
    }

    @Test
    fun `a deleted page is kept so undeleting puts it back`() = runTest {
        val pages = FakePageService("volcano" to "==English==")

        pages.delete(pages.ref("volcano"), reason = "test")
        pages.text("volcano").shouldBeNull()

        pages.undelete(pages.ref("volcano"), reason = "test")
        pages.text("volcano") shouldBe "==English=="
    }

    @Test
    fun `watching is recorded and unwatching takes it back off`() = runTest {
        val pages = FakePageService("volcano" to "x")

        pages.watch(listOf(pages.ref("volcano")))
        pages.isWatched("volcano") shouldBe true

        pages.watch(listOf(pages.ref("volcano")), watch = false)
        pages.isWatched("volcano") shouldBe false
    }

    @Test
    fun `protections read back what was set and nothing for a page never protected`() = runTest {
        val pages = FakePageService("volcano" to "x")
        val locked = listOf(Protection(action = "edit", level = "sysop"))

        pages.protect(pages.ref("volcano"), locked, reason = "vandalism")

        pages.protections(listOf(pages.ref("volcano"))).values.single() shouldBe locked
        pages.protections(listOf(pages.ref("other"))) shouldBe emptyMap()
    }

    @Test
    fun `expanding returns the text unchanged rather than pretending to be a parser`() = runTest {
        val pages = FakePageService("volcano" to "x")

        pages.expandText("{{lang|en}}") shouldBe "{{lang|en}}"
    }

    @Test
    fun `a test can say what expansion produces`() = runTest {
        val pages =
            FakePageService(
                texts = mapOf("volcano" to "x"),
                expander = { text, title -> "${title?.title?.text}: ${text.removeSurrounding("{{", "}}")}" },
            )

        pages.expandText("{{lang|en}}", pages.ref("volcano")) shouldBe "volcano: lang|en"
    }

    @Test
    fun `a page in another namespace is a different page`() = runTest {
        val pages = FakePageService("foo" to "main", "Template:foo" to "template")

        pages.text("foo") shouldBe "main"
        pages.text("Template:Foo") shouldBe "template"
        pages.content(pages.ref("foo", Namespace.TEMPLATE))?.text shouldBe "template"
        pages.content(pages.ref("foo"))?.text shouldBe "main"
    }

    @Test
    fun `each saved edit gives the page a new revision which a read then reports`() = runTest {
        val pages = FakePageService("volcano" to "a", "vulcan" to "b")
        val ref = pages.ref("volcano")

        val first = pages.edit(ref) { text = "a2" }.shouldBeInstanceOf<EditOutcome.Saved>()
        val second = pages.edit(ref) { text = "a3" }.shouldBeInstanceOf<EditOutcome.Saved>()

        first.previousRevision shouldBe RevisionId(FakePageService.INITIAL_REVISION)
        second.previousRevision shouldBe first.revision
        pages.content(ref)?.revisionId shouldBe second.revision
        pages.revision("volcano") shouldBe second.revision
        pages.revision("vulcan") shouldBe RevisionId(FakePageService.INITIAL_REVISION)
        pages.revision("Nope").shouldBeNull()
    }

    @Test
    fun `an edit based on a revision the page has moved past is a conflict`() = runTest {
        val pages = FakePageService("volcano" to "a")
        val ref = pages.ref("volcano")
        val read = checkNotNull(pages.content(ref))

        pages.edit(ref) { text = "someone else" }
        val outcome =
            pages.edit(ref) {
                text = "mine"
                baseRevision = read.revisionId
            }

        outcome.shouldBeInstanceOf<EditOutcome.Conflict>()
        pages.text("volcano") shouldBe "someone else"
    }

    @Test
    fun `an edit to a page deleted since it was read recreates it unless it says noCreate`() = runTest {
        val pages = FakePageService("volcano" to "a")
        val ref = pages.ref("volcano")
        val read = checkNotNull(pages.content(ref))

        pages.delete(ref, reason = "")
        pages
            .edit(ref) {
                text = "b"
                baseRevision = read.revisionId
                noCreate = true
            }
            .shouldBeInstanceOf<EditOutcome.Rejected>()
            .code shouldBe "missingtitle"
        pages.exists(ref) shouldBe false

        pages
            .edit(ref) {
                text = "b"
                baseRevision = read.revisionId
            }
            .shouldBeInstanceOf<EditOutcome.Saved>()
        pages.text("volcano") shouldBe "b"
    }

    @Test
    fun `noCreate refuses a missing page and createOnly an existing one`() = runTest {
        val pages = FakePageService("volcano" to "a")

        pages
            .edit(pages.ref("Nope")) {
                text = "b"
                noCreate = true
            }
            .shouldBeInstanceOf<EditOutcome.Rejected>()
            .code shouldBe "missingtitle"
        pages
            .edit(pages.ref("volcano")) {
                text = "b"
                createOnly = true
            }
            .shouldBeInstanceOf<EditOutcome.PageStateChanged>()
            .wasDeleted shouldBe false
        pages.edit(pages.ref("Fresh")) {
            text = "new"
            createOnly = true
        }

        pages.exists(pages.ref("Nope")) shouldBe false
        pages.text("Fresh") shouldBe "new"
        pages.text("volcano") shouldBe "a"
    }

    @Test
    fun `an edit a wiki would reject as contradictory is rejected before anything changes`() = runTest {
        val pages = FakePageService("volcano" to "a")

        assertFailsWith<IllegalArgumentException> {
            pages.edit(pages.ref("volcano")) {
                text = "b"
                noCreate = true
                createOnly = true
            }
        }
        assertFailsWith<IllegalArgumentException> { pages.edit(pages.ref("volcano")) { summary = "nothing" } }
        pages.text("volcano") shouldBe "a"
    }

    @Test
    fun `text can be added before or after what is there or as a new section`() = runTest {
        val pages = FakePageService("volcano" to "body", "talk" to "")

        pages.edit(pages.ref("volcano")) { prependText = "top\n" }
        pages.edit(pages.ref("volcano")) { appendText = "\nend" }
        pages.edit(pages.ref("volcano")) {
            section = "new"
            sectionTitle = "Note"
            text = "Hello."
        }
        pages.edit(pages.ref("talk")) {
            section = "new"
            sectionTitle = "First"
            text = "Hi."
        }
        pages.edit(pages.ref("talk")) {
            section = "new"
            summary = "Second"
            text = "Again."
        }

        pages.text("volcano") shouldBe "top\nbody\nend\n\n== Note ==\nHello."
        pages.text("talk") shouldBe "== First ==\nHi.\n\n== Second ==\nAgain."
    }

    @Test
    fun `a new section with no title or summary has no heading and one may be appended rather than given`() =
        runTest {
            val pages = FakePageService("talk" to "First.")

            pages.edit(pages.ref("talk")) {
                section = "new"
                text = "Untitled."
            }
            pages.edit(pages.ref("talk")) {
                section = "new"
                sectionTitle = "Added"
                appendText = "Appended."
            }

            pages.text("talk") shouldBe "First.\n\nUntitled.\n\n== Added ==\nAppended."
        }

    @Test
    fun `a new section given as prepended text holds that text as a wiki makes it`() = runTest {
        val pages = FakePageService("talk" to "First.")

        pages.edit(pages.ref("talk")) {
            section = "new"
            sectionTitle = "Prepended"
            prependText = "Before."
        }

        pages.text("talk") shouldBe "First.\n\n== Prepended ==\nBefore."
    }

    @Test
    fun `a new section or appended text on a page that does not exist creates it with only that`() = runTest {
        val pages = FakePageService()

        pages.edit(pages.ref("talk")) {
            section = "new"
            sectionTitle = "First"
            text = "Hi."
        }
        pages.edit(pages.ref("log")) { appendText = "entry" }

        pages.text("talk") shouldBe "== First ==\nHi."
        pages.text("log") shouldBe "entry"
    }

    @Test
    fun `a numbered section edit is not something the fake can do so it says so`() = runTest {
        val pages = FakePageService("volcano" to "== a ==\nx")

        assertFailsWith<NotImplementedError> {
            pages.edit(pages.ref("volcano")) {
                section = "1"
                text = "== a ==\ny"
            }
        }
    }

    /** A service that was not handed in still refuses, rather than answering with nothing. */
    @Test
    fun `a transport handed in is the one the fake wiki and its tokens talk to`() = runTest {
        val transport = MockTransport { request ->
            MockTransport.json("""{"query":{"tokens":{"csrftoken":"abc+\\"}},"asked":"${request.action}"}""")
        }
        val pages = FakePageService("volcano" to "x")
        val wiki = FakeWiki(pages = pages, transport = transport)

        wiki.transport.call(ApiRequest.of("query", "meta" to "siteinfo"))["asked"].toString() shouldBe
            "\"query\""
        wiki.tokens.token() shouldBe "abc+\\"
        transport.requests.map { it.params["meta"] } shouldBe listOf("siteinfo", "tokens")
        wiki.pages shouldBe pages
        assertFailsWith<NotImplementedError> { wiki.lists }
    }

    @Test
    fun `a fake wiki parses as Wikimedia's wikis do without asking its transport`() = runTest {
        val wiki = FakeWiki("volcano" to "x")

        wiki.parseOptions() shouldBe ParseOptions.DEFAULT
        wiki.titleRules() shouldBe TitleRules.DEFAULT
    }

    @Test
    fun `the pages redirecting to a page are found in its text in the namespaces asked for`() = runTest {
        val pages =
            FakePageService(
                "Volcano" to "==English==",
                "Volcanoes" to "#REDIRECT [[Volcano]]",
                "Template:Volcano" to "#redirect [[volcano]]",
                "Lava" to "no redirect here",
            )
        val volcano = pages.ref("Volcano")

        pages.redirectsTo(listOf(volcano)) shouldBe
            mapOf(volcano to listOf(pages.ref("Volcanoes"), pages.ref("Volcano", Namespace.TEMPLATE)))
        pages.redirectsTo(listOf(volcano), setOf(Namespace.TEMPLATE)) shouldBe
            mapOf(volcano to listOf(pages.ref("Volcano", Namespace.TEMPLATE)))
        pages.redirectsTo(listOf(pages.ref("Lava"))) shouldBe emptyMap()
    }

    @Test
    fun `moving deleting or undeleting a page the fake does not hold changes nothing`() = runTest {
        val pages = FakePageService("volcano" to "x")

        pages.move(pages.ref("Nope"), pages.ref("Elsewhere")).title.text shouldBe "Elsewhere"
        pages.delete(pages.ref("Nope"))
        pages.undelete(pages.ref("Nope"))

        pages.text("Elsewhere").shouldBeNull()
        pages.text("Nope").shouldBeNull()
        pages.revision("Nope").shouldBeNull()
        pages.text("volcano") shouldBe "x"
    }

    @Test
    fun `a title no wiki would accept is kept as written the fake not being a title validator`() = runTest {
        val pages = FakePageService("a|b" to "x")

        pages.text("a|b") shouldBe "x"
        pages.content(pages.ref("a|b"))?.text shouldBe "x"
    }

    @Test
    fun `a purge is recorded and says which pages the fake holds`() = runTest {
        val pages = FakePageService("volcano" to "x")
        val held = pages.ref("volcano")
        val gone = pages.ref("crater")

        pages.purge(listOf(held), forceLinkUpdate = true)
        val results = pages.purgeResults(listOf(held, gone))

        results shouldBe mapOf(held to PurgeStatus.PURGED, gone to PurgeStatus.MISSING)
        pages.purges shouldBe listOf(FakePurge(listOf(held), true), FakePurge(listOf(held, gone), false))
    }

    @Test
    fun `the administrative actions run without doing anything`() = runTest {
        val pages = FakePageService("volcano" to "x")
        val ref = pages.ref("volcano")

        pages.purge(listOf(ref))
        pages.mergeHistory(ref, pages.ref("Volcano"))
        pages.importPage(source = "enwiki", page = "Volcano")
        pages.setLanguage(ref, LangCode("fr"), reason = "wrong language")
        pages.changeContentModel(ref, model = "wikitext", summary = "")

        pages.text("volcano") shouldBe "x"
    }

    @Test
    fun `the link and category queries answer empty so a code path reading them runs`() = runTest {
        val pages = FakePageService("volcano" to "x")
        val refs = listOf(pages.ref("volcano"))

        pages.backlinksOf(refs) shouldBe emptyMap()
        pages.transclusionsOf(refs) shouldBe emptyMap()
        pages.fileUsageOf(refs) shouldBe emptyMap()
        pages.categoryInfo(refs) shouldBe emptyMap()
        pages.contributors(refs) shouldBe emptyMap()
    }

    @Test
    fun `the fake refuses nothing a bot under test not being tested on its permissions`() = runTest {
        val pages = FakePageService("volcano" to "x")

        val checks = pages.testActions(listOf(pages.ref("volcano")), setOf("edit"))

        checks.values.single().allows("edit") shouldBe true
    }

    @Test
    fun `contents fetches many pages and leaves out the ones that are missing`() = runTest {
        val pages = FakePageService("volcano" to "a", "vulcan" to "b")

        val found = pages.contents(listOf(pages.ref("volcano"), pages.ref("vulcan"), pages.ref("Nope")))

        found.size shouldBe 2
    }

    @Test
    fun `edits made from many threads at once are all kept`() = runTest {
        val pages = FakePageService("shared" to "")
        val writers = 16
        val each = 100

        val outcomes =
            withContext(Dispatchers.Default) {
                (0 until writers)
                    .map { writer ->
                        async {
                            val own = pages.ref("Page $writer")
                            (0 until each).flatMap { n ->
                                pages.watch(listOf(own))
                                pages.exists(pages.ref("shared")) shouldBe true
                                listOf(
                                    pages.edit(own) { appendText = "$n," },
                                    pages.edit(pages.ref("shared")) { appendText = "$writer.$n," },
                                )
                            }
                        }
                    }
                    .awaitAll()
                    .flatten()
            }

        val total = writers * each * 2
        val first = FakePageService.INITIAL_REVISION + 1
        outcomes.map { it.shouldBeInstanceOf<EditOutcome.Saved>().revision }.toSet() shouldBe
            (first until first + total).map(::RevisionId).toSet()
        pages.edits.size shouldBe total
        val shared = pages.text("shared").orEmpty().split(",")
        for (writer in 0 until writers) {
            pages.text("Page $writer") shouldBe (0 until each).joinToString("") { "$it," }
            pages.isWatched("Page $writer") shouldBe true
            shared.filter { it.startsWith("$writer.") } shouldBe (0 until each).map { "$writer.$it" }
        }
    }
}

package com.fenakhay.kwikibot.bot.fix

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.HistoryOrder
import com.fenakhay.kwikibot.client.service.LogService
import com.fenakhay.kwikibot.client.service.ParseProperty
import com.fenakhay.kwikibot.client.service.RenderService
import com.fenakhay.kwikibot.client.service.RevisionPart
import com.fenakhay.kwikibot.client.service.RevisionService
import com.fenakhay.kwikibot.client.service.TimeOrder
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.log.LogDetails
import com.fenakhay.kwikibot.model.log.LogEvent
import com.fenakhay.kwikibot.model.log.RecentChange
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.Revision
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.render.ParsedPage
import com.fenakhay.kwikibot.model.render.RenderedSection
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.protocol.decode.OptionSet
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class RedirectFixerTest {

    private val moves = mutableMapOf<Title.Local, Title.Local>()

    private val anchors = mutableMapOf<Title.Local, List<String>>()

    private val html = mutableMapOf<Title.Local, String>()

    private var before: String? = null

    private var lastEdit: Revision? =
        Revision(RevisionId(2), RevisionId(1), Instant.parse("2026-11-02T00:00:00Z"))

    @Test
    fun `a double redirect is pointed at the end of its chain keeping its own section`() = runTest {
        val wiki =
            wiki(
                "A" to "#REDIRECT [[B#Own]]",
                "B" to "#REDIRECT [[C#Theirs]]",
                "C" to "#REDIRECT [[D]]",
                "D" to "x",
            )
        anchors[title("D")] = listOf("Own")

        val fix = RedirectFixer(wiki).examine(wiki.content("A")).shouldBeInstanceOf<RedirectFix.Retarget>()

        fix.text shouldBe "#REDIRECT [[D#Own]]"
        fix.target shouldBe Title.Local(Namespace.MAIN, "D", "Own")
        fix.bypassed shouldBe Title.Local(Namespace.MAIN, "B")
        fix.movedFrom shouldBe null
    }

    @Test
    fun `a section the page at the end lacks is left alone and one only an element names is kept`() =
        runTest {
            val wiki = wiki("A" to "#REDIRECT [[B]]", "B" to "#REDIRECT [[C#Gone]]", "C" to "x")
            val more = wiki("A" to "#REDIRECT [[B#Kept here]]", "B" to "#REDIRECT [[C]]", "C" to "x")
            anchors[title("C")] = listOf("Other")
            html[title("C")] = """<span id="Kept_here"></span>"""

            RedirectFixer(wiki).examine(wiki.content("A")) shouldBe RedirectFix.Leave("C has no section Gone")
            RedirectFixer(more)
                .examine(more.content("A"))
                .shouldBeInstanceOf<RedirectFix.Retarget>()
                .text shouldBe "#REDIRECT [[C#Kept here]]"
        }

    @Test
    fun `a missing page that was moved is followed and one that was not makes the redirect broken`() =
        runTest {
            val wiki =
                wiki(
                    "A" to "#REDIRECT [[Old]]",
                    "B" to "#REDIRECT [[Gone]]",
                    "New" to "#REDIRECT [[Final]]",
                    "Final" to "x",
                    "C" to "#REDIRECT [[Through]]",
                    "Through" to "#REDIRECT [[Gone]]",
                )
            moves[title("Old")] = title("New")

            val moved =
                RedirectFixer(wiki).examine(wiki.content("A")).shouldBeInstanceOf<RedirectFix.Retarget>()

            moved.text shouldBe "#REDIRECT [[Final]]"
            moved.movedFrom shouldBe Title.Local(Namespace.MAIN, "Old")
            RedirectFixer(wiki).examine(wiki.content("B")) shouldBe
                RedirectFix.Broken(Title.Local(Namespace.MAIN, "Gone"))
            RedirectFixer(wiki).examine(wiki.content("C")) shouldBe
                RedirectFix.Broken(Title.Local(Namespace.MAIN, "Gone"))
        }

    @Test
    fun `loops long chains other wikis and targets that are not redirects are left alone`() = runTest {
        val wiki =
            wiki(
                "A" to "#REDIRECT [[B]]",
                "B" to "#REDIRECT [[A]]",
                "M" to "#REDIRECT [[Moved away]]",
                "Plain" to "#REDIRECT [[Page]]",
                "Page" to "x",
                "Hops" to "#REDIRECT [[H1]]",
                "H1" to "#REDIRECT [[H2]]",
                "H2" to "#REDIRECT [[H3]]",
                "H3" to "x",
            )
        moves[title("Moved away")] = title("M")

        RedirectFixer(wiki).examine(wiki.content("A")) shouldBe RedirectFix.Leave("a redirect loop")
        RedirectFixer(wiki).examine(wiki.content("M")) shouldBe RedirectFix.Leave("a redirect loop")
        RedirectFixer(wiki).examine(wiki.content("Plain")) shouldBe
            RedirectFix.Leave("its target is not a redirect")
        RedirectFixer(wiki, maxHops = 2).examine(wiki.content("Hops")) shouldBe
            RedirectFix.Leave("more than 2 redirects in a row")
        RedirectFixer(wiki).examine(wiki.content("Page")) shouldBe RedirectFix.Leave("not a redirect")
    }

    @Test
    fun `a broken redirect that holds more than a redirect or points at a user page is left alone`() =
        runTest {
            val wiki =
                wiki(
                    "Kept" to "#REDIRECT [[Gone]]\nAn article people wrote.",
                    "Tidy" to "#REDIRECT [[Gone]]\n{{R from move}}\n[[Category:Redirects]]\n<!-- note -->",
                    "User" to "#REDIRECT [[User:Someone]]",
                )
            val fixer = RedirectFixer(wiki)

            fixer.examine(wiki.content("Kept")) shouldBe RedirectFix.Leave("it holds more than a redirect")
            fixer.examine(wiki.content("Tidy")).shouldBeInstanceOf<RedirectFix.Broken>()
            fixer.examine(wiki.content("User")).shouldBeInstanceOf<RedirectFix.Leave>()
            fixer.holdsMoreThanRedirect(wiki.content("Kept")) shouldBe true
        }

    @Test
    fun `a category or file target is written with a colon and moves and last edits are told`() = runTest {
        val wiki =
            wiki(
                "A" to "#REDIRECT [[:Category:B]]",
                "Category:B" to "#REDIRECT [[:Category:C]]",
                "Category:C" to "x",
            )
        moves[title("Category:B")] = title("Category:Other")
        before = "#REDIRECT [[:Category:C]]"
        val fixer = RedirectFixer(wiki)

        val fix = fixer.examine(wiki.content("A")).shouldBeInstanceOf<RedirectFix.Retarget>()

        fix.text shouldBe "#REDIRECT [[:Category:C]]"
        fixer.wasLeftByMove(Title.Local(Namespace.CATEGORY, "B")) shouldBe true
        fixer.wasLeftByMove(Title.Local(Namespace.CATEGORY, "C")) shouldBe false
        fixer.wouldUndoLastEdit(wiki.content("A"), fix.text) shouldBe true
        fixer.wouldUndoLastEdit(wiki.content("A"), "#REDIRECT [[Somewhere]]") shouldBe false
        before = null
        fixer.wouldUndoLastEdit(wiki.content("A"), fix.text) shouldBe false
    }

    @Test
    fun `a redirect off the wiki or through a page that points off it is left alone`() = runTest {
        val wiki = wiki("A" to "#REDIRECT [[<off>]]", "B" to "#REDIRECT [[C]]", "C" to "#REDIRECT [[<off>]]")
        val fixer = RedirectFixer(wiki)

        fixer.examine(wiki.content("A")) shouldBe
            RedirectFix.Leave("it does not point at a page on this wiki")
        fixer.examine(wiki.content("B")) shouldBe
            RedirectFix.Leave("it does not point at a page on this wiki")
    }

    @Test
    fun `a chain through two moves is told where it was first moved from`() = runTest {
        val wiki = wiki("A" to "#REDIRECT [[First]]", "End" to "x")
        moves[title("First")] = title("Second")
        moves[title("Second")] = title("End")

        val fix = RedirectFixer(wiki).examine(wiki.content("A")).shouldBeInstanceOf<RedirectFix.Retarget>()

        fix.text shouldBe "#REDIRECT [[End]]"
        fix.movedFrom shouldBe title("First")
    }

    @Test
    fun `a redirect whose text has no link to point or already points at the end is left alone`() = runTest {
        val wiki = wiki("B" to "#REDIRECT [[C]]", "C" to "x")
        val ref = PageRef(WikiId("testwiki"), title("A"))
        val unlinked = PageContent(ref, RevisionId(1), "#REDIRECT C", redirectTarget = title("B"))
        val pointed = PageContent(ref, RevisionId(1), "#REDIRECT [[C]]", redirectTarget = title("B"))

        RedirectFixer(wiki).examine(unlinked) shouldBe RedirectFix.Leave("no link to change")
        RedirectFixer(wiki).examine(pointed) shouldBe RedirectFix.Leave("no link to change")
    }

    @Test
    fun `a heading or a link off the wiki after the redirect is more than a redirect holds`() = runTest {
        val wiki =
            wiki(
                "Headed" to "#REDIRECT [[Gone]]\n== Notes ==",
                "Linked" to "#REDIRECT [[Gone]]\n[[Talk:]]",
                "Related" to "#REDIRECT [[Gone]]\n[[Lava]]",
            )
        val fixer = RedirectFixer(wiki)

        fixer.holdsMoreThanRedirect(wiki.content("Headed")) shouldBe true
        fixer.holdsMoreThanRedirect(wiki.content("Linked")) shouldBe true
        fixer.holdsMoreThanRedirect(wiki.content("Related")) shouldBe true
    }

    @Test
    fun `a page with no history or with only its first revision has no last edit to undo`() = runTest {
        val wiki = wiki("A" to "#REDIRECT [[B]]")
        before = "#REDIRECT [[B]]"
        val fixer = RedirectFixer(wiki)

        lastEdit = Revision(RevisionId(1), null, Instant.parse("2026-11-02T00:00:00Z"))
        fixer.wouldUndoLastEdit(wiki.content("A"), "#REDIRECT [[B]]") shouldBe false
        lastEdit = null
        fixer.wouldUndoLastEdit(wiki.content("A"), "#REDIRECT [[B]]") shouldBe false
    }

    private fun title(text: String): Title.Local = Title.parse(text) as Title.Local

    private fun wiki(vararg texts: Pair<String, String>): Wiki =
        FakeWiki(
            pages = FakePageService(texts.toMap()),
            logs = logs,
            renderer = renderer,
            revisions = revisions,
        )

    private suspend fun Wiki.content(title: String): PageContent = checkNotNull(pages.content(ref(title)))

    private val logs =
        object : LogService {
            override fun events(
                type: String?,
                action: String?,
                user: String?,
                page: PageRef?,
                namespaces: Set<Namespace>,
                order: TimeOrder,
                start: Instant?,
                end: Instant?,
                limit: Int?,
            ): Flow<LogEvent> {
                val target = page?.let { moves[it.title] } ?: return emptyFlow()
                val moved = Instant.parse("2026-11-01T00:00:00Z")
                return flowOf(
                    LogEvent(1, "move", "move", page, "Mover", moved, "", details = LogDetails.Move(target))
                )
            }

            override fun recentChanges(
                namespaces: Set<Namespace>,
                types: Set<String>,
                user: String?,
                show: OptionSet,
                tag: String?,
                topOnly: Boolean,
                order: TimeOrder,
                start: Instant?,
                end: Instant?,
                limit: Int?,
            ): Flow<RecentChange> = emptyFlow()

            override fun watchlistChanges(
                namespaces: Set<Namespace>,
                types: Set<String>,
                show: OptionSet,
                allRevisions: Boolean,
                order: TimeOrder,
                start: Instant?,
                end: Instant?,
                limit: Int?,
            ): Flow<RecentChange> = emptyFlow()
        }

    private val renderer =
        object : RenderService {
            override suspend fun sections(page: PageRef): List<RenderedSection> =
                anchors[page.title].orEmpty().mapIndexed { index, anchor ->
                    RenderedSection(
                        "${index + 1}",
                        anchor,
                        2,
                        1,
                        "${index + 1}",
                        anchor.replace(' ', '_'),
                        null,
                    )
                }

            override suspend fun render(page: PageRef): String = html[page.title].orEmpty()

            override suspend fun renderText(wikitext: String, context: PageRef): String = unused()

            override suspend fun resolve(page: PageRef, properties: Set<ParseProperty>): ParsedPage = unused()

            override suspend fun resolveText(
                wikitext: String,
                context: PageRef,
                properties: Set<ParseProperty>,
            ): ParsedPage = unused()
        }

    private val revisions =
        object : RevisionService {
            override fun history(
                page: PageRef,
                order: HistoryOrder,
                start: Instant?,
                end: Instant?,
                user: String?,
                excludeUser: String?,
                limit: Int?,
            ): Flow<Revision> = lastEdit?.let { flowOf(it) } ?: emptyFlow()

            override suspend fun contentAt(revision: RevisionId): PageContent? = before?.let {
                PageContent(PageRef(WikiId("testwiki"), title("A")), revision, it)
            }

            override suspend fun byId(ids: Collection<RevisionId>): Map<RevisionId, Revision> = unused()

            override suspend fun compare(from: RevisionId, to: RevisionId): String = unused()

            override fun allRevisions(
                namespaces: Set<Namespace>,
                user: String?,
                order: HistoryOrder,
                start: Instant?,
                end: Instant?,
                limit: Int?,
            ): Flow<Revision> = unused()

            override fun deletedHistory(page: PageRef, order: HistoryOrder, limit: Int?): Flow<Revision> =
                unused()

            override fun allDeletedRevisions(
                namespaces: Set<Namespace>,
                user: String?,
                order: HistoryOrder,
                start: Instant?,
                end: Instant?,
                limit: Int?,
            ): Flow<Revision> = unused()

            override suspend fun revisionDelete(
                page: PageRef,
                revisions: Collection<RevisionId>,
                hide: Set<RevisionPart>,
                show: Set<RevisionPart>,
                reason: String,
                suppress: Boolean,
            ): Unit = unused()
        }

    private fun unused(): Nothing = error("not used by a redirect fixer")
}

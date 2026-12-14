package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.bot.run.Edit
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.botRun
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.test.Test
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

@OptIn(ExperimentalAtomicApi::class)
class DumpSourceTest {

    @Test
    fun `a dump gives its pages with their text in the namespaces asked for`() = runTest {
        val dump = dumpFile("pages")
        try {
            val wiki = FakeWiki()

            val all = PageSource.dump(dump).contents(wiki).toList()
            val categories = PageSourceSpec.parse("dump:$dump@14").pages(wiki).toList()
            val both = PageSourceSpec.parse("dump:$dump@0, 14").pages(wiki).toList()

            all.map { it.title.text to it.text } shouldBe
                listOf("Volcano" to "lava & ash", "Volcanoes" to "[[Category:Geology]]")
            all.first().revisionId shouldBe RevisionId(10)
            all.last().title.namespace shouldBe Namespace.CATEGORY
            categories.map { it.title.text } shouldBe listOf("Volcanoes")
            both.size shouldBe 2
            PageSourceSpec.parse("dump:$dump").shouldBeInstanceOf<ContentPageSource>()
        } finally {
            SystemFileSystem.delete(dump, mustExist = false)
        }
    }

    @Test
    fun `a dry run over a dump works on the dump's text and reads nothing from the wiki`() = runTest {
        val dump = dumpFile("dry")
        try {
            val reads = AtomicInt(0)
            val pages = reading(FakePageService(mapOf("Volcano" to "wiki text")), reads)
            val wiki = FakeWiki(pages)
            val seen = mutableListOf<PageOutcome>()

            val report =
                botRun(pages, StopPolicy.NONE, null) {
                    source(PageSourceSpec.parse("dump:$dump@0"), wiki)
                    transform { Edit(it.text.replace("ash", "tephra"), "naming the ash") }
                    readBatch = 2
                    onOutcome = { seen += it }
                }

            report.pending shouldBe 1
            reads.load() shouldBe 0
            val pending = seen.single().shouldBeInstanceOf<PageOutcome.Pending>()
            pending.before shouldBe "lava & ash"
            pending.edit.text shouldBe "lava & tephra"
        } finally {
            SystemFileSystem.delete(dump, mustExist = false)
        }
    }

    @Test
    fun `a run that saves over a dump reads each page fresh from the wiki`() = runTest {
        val dump = dumpFile("save")
        try {
            val reads = AtomicInt(0)
            val fake = FakePageService(mapOf("Volcano" to "wiki text"))
            val pages = reading(fake, reads)
            val read = mutableListOf<String>()

            val report =
                botRun(pages, StopPolicy.NONE, null) {
                    source(PageSource.dump(dump, setOf(0)), FakeWiki(pages))
                    transform {
                        read += it.text
                        Edit(it.text + " and more", "adding")
                    }
                    dryRun = false
                }

            report.saved shouldBe 1
            read shouldBe listOf("wiki text")
            fake.text("Volcano") shouldBe "wiki text and more"
            (reads.load() > 0) shouldBe true
        } finally {
            SystemFileSystem.delete(dump, mustExist = false)
        }
    }

    /** [pages], counting every read of a page's text in [reads]. */
    private fun reading(pages: PageService, reads: AtomicInt): PageService =
        object : PageService by pages {
            override suspend fun content(ref: PageRef): PageContent? {
                val _ = reads.incrementAndFetch()
                return pages.content(ref)
            }

            override suspend fun contents(refs: Collection<PageRef>): Map<PageRef, PageContent> {
                val _ = reads.incrementAndFetch()
                return pages.contents(refs)
            }

            override suspend fun freshContents(refs: Collection<PageRef>): Map<PageRef, PageContent> {
                val _ = reads.incrementAndFetch()
                return pages.freshContents(refs)
            }
        }

    /** A dump of two pages, one in the main namespace and one in the category namespace. */
    private fun dumpFile(name: String): Path {
        val file = Path(temporaryDirectory("kwikibot-dump-source"), "$name.xml")
        SystemFileSystem.sink(file).buffered().use { it.writeString(DUMP) }
        return file
    }

    private companion object {
        val DUMP =
            """
            <mediawiki xmlns="http://www.mediawiki.org/xml/export-0.11/" version="0.11" xml:lang="en">
              <page>
                <title>Volcano</title>
                <ns>0</ns>
                <id>1</id>
                <revision>
                  <id>10</id>
                  <timestamp>2026-11-01T00:00:00Z</timestamp>
                  <contributor><username>Editor</username><id>5</id></contributor>
                  <model>wikitext</model>
                  <format>text/x-wiki</format>
                  <text bytes="10" xml:space="preserve">lava &amp; ash</text>
                </revision>
              </page>
              <page>
                <title>Category:Volcanoes</title>
                <ns>14</ns>
                <id>2</id>
                <revision>
                  <id>20</id>
                  <timestamp>2026-11-01T00:00:00Z</timestamp>
                  <contributor><username>Editor</username><id>5</id></contributor>
                  <model>wikitext</model>
                  <format>text/x-wiki</format>
                  <text bytes="20" xml:space="preserve">[[Category:Geology]]</text>
                </revision>
              </page>
            </mediawiki>
            """
                .trimIndent()
    }
}

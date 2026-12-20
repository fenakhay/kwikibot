package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.bot.run.Edit
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.RunState
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.botRun
import com.fenakhay.kwikibot.bot.temporaryDirectory
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.model.dump.DumpCache
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.ContentModel
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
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
    fun `a run that saves over a dump decides on the dump and saves from the wiki's own text`() = runTest {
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
            read shouldBe listOf("lava & ash", "wiki text")
            fake.text("Volcano") shouldBe "wiki text and more"
            (reads.load() > 0) shouldBe true
        } finally {
            SystemFileSystem.delete(dump, mustExist = false)
        }
    }

    @Test
    fun `a saving run reads only the pages the dump would change unless told to read all`() = runTest {
        val dump = dumpFile("filter")
        try {
            for (everyPage in listOf(false, true)) {
                val reads = AtomicInt(0)
                val fake =
                    FakePageService(mapOf("Volcano" to "lava & ash", "Category:Volcanoes" to "geology"))
                val pages = reading(fake, reads)
                val seen = mutableListOf<PageOutcome>()

                val report =
                    botRun(pages, StopPolicy.NONE, null) {
                        source(PageSource.dump(dump), FakeWiki(pages))
                        transform {
                            if ("ash" in it.text) Edit(it.text.replace("ash", "tephra"), "naming") else null
                        }
                        dryRun = false
                        recheckEveryPage = everyPage
                        onOutcome = { seen += it }
                    }

                report.saved shouldBe 1
                reads.load() shouldBe if (everyPage) 2 else 1
                fake.text("Volcano") shouldBe "lava & tephra"
            }
        } finally {
            SystemFileSystem.delete(dump, mustExist = false)
        }
    }

    @Test
    fun `a wikidump source reads the newest dump on disk and names its release`() = runTest {
        val shared = temporaryDirectory("kwikibot-public-dumps")
        val release = Path(shared, "other/mediawiki_content_current/testwiki/2026-11-01/xml/bzip2")
        SystemFileSystem.createDirectories(release)
        SystemFileSystem.sink(Path(release, "testwiki-2026-11-01-p1p2.xml")).buffered().use {
            it.writeString(DUMP)
        }
        SystemFileSystem.sink(Path(release, "SHA256SUMS")).buffered().use {
            it.writeString("${"0".repeat(64)}  testwiki-2026-11-01-p1p2.xml\n")
        }
        val before = dumpCaches
        dumpCaches = { DumpCache(temporaryDirectory("kwikibot-dumps"), listOf(shared)) }
        try {
            val wiki = FakeWiki()
            val source = PageSourceSpec.parse("wikidump:@0").shouldBeInstanceOf<ContentPageSource>()

            source.pages(wiki).toList().map { it.title.text } shouldBe listOf("Volcano")
            source.version(wiki) shouldBe "testwiki-current-2026-11-01"
            PageSourceSpec.parse("wikidump:testwiki/2026-11-01").pages(wiki).toList().size shouldBe 2
            shouldThrow<IllegalStateException> {
                    PageSourceSpec.parse("wikidump:otherwiki/articles").pages(wiki).toList()
                }
                .message
                .orEmpty() shouldContain "kwikibot dump get otherwiki --set articles"
        } finally {
            dumpCaches = before
        }
    }

    @Test
    fun `a dump source given a release's directory reads the release and refuses any other directory`() =
        runTest {
            val shared = temporaryDirectory("kwikibot-public-dumps")
            val release = Path(shared, "other/mediawiki_content_current/testwiki/2026-11-01/xml/bzip2")
            SystemFileSystem.createDirectories(release)
            SystemFileSystem.sink(Path(release, "testwiki-2026-11-01-p1p2.xml")).buffered().use {
                it.writeString(DUMP)
            }
            SystemFileSystem.sink(Path(release, "SHA256SUMS")).buffered().use {
                it.writeString("${"0".repeat(64)}  testwiki-2026-11-01-p1p2.xml\n")
            }
            val wiki = FakeWiki()

            val source = PageSourceSpec.parse("dump:$release@0").shouldBeInstanceOf<ContentPageSource>()

            source.pages(wiki).toList().map { it.title.text } shouldBe listOf("Volcano")
            source.version(wiki) shouldBe "testwiki-current-2026-11-01"
            shouldThrow<IllegalArgumentException> { PageSourceSpec.parse("dump:$shared") }
                .message
                .orEmpty() shouldContain "holds no release"
        }

    @Test
    fun `a wikidump source that names something else or the whole history is refused when it is read`() {
        for (spec in
            listOf("wikidump:/history", "wikidump:EnWiki", "wikidump:w/sometime", "wikidump:w@zero")) {
            shouldThrow<IllegalArgumentException> { PageSourceSpec.parse(spec) }
        }
        PageSourceSpec.parse("wikidump:enwiktionary/multistream/20261101@0,14")
            .shouldBeInstanceOf<ContentPageSource>()
    }

    @Test
    fun `a run over a dump keeps its state under the release when it was given no version`() = runTest {
        val dump = dumpFile("state")
        val directory = temporaryDirectory("kwikibot-dump-state")
        try {
            val pages = FakePageService(mapOf("Volcano" to "x"))
            val source =
                object : ContentPageSource by PageSource.dump(dump) {
                    override fun version(wiki: Wiki): String = "testwiki-current-2026-11-01"
                }
            RunState(directory).use { state ->
                botRun(pages, StopPolicy.NONE, null) {
                    source(source, FakeWiki(pages))
                    transform { null }
                    this.state = state
                }
            }

            Path(directory, "state.json").readText() shouldContain "testwiki-current-2026-11-01"
        } finally {
            SystemFileSystem.delete(dump, mustExist = false)
        }
    }

    @Test
    fun `a dump page with no model is wikitext and a redirect names its target unless it is no title`() =
        runTest {
            val file = Path(temporaryDirectory("kwikibot-dump-source"), "redirects.xml")
            SystemFileSystem.sink(file).buffered().use { it.writeString(REDIRECTS) }
            try {
                val pages = PageSource.dump(file).contents(FakeWiki()).toList()

                pages.map { it.contentModel } shouldBe listOf(ContentModel.WIKITEXT, ContentModel.WIKITEXT)
                pages.first().redirectTarget shouldBe Title.Local(Namespace.MAIN, "Lava")
                pages.last().redirectTarget shouldBe null
            } finally {
                SystemFileSystem.delete(file, mustExist = false)
            }
        }

    @Test
    fun `a dump whose path holds an at sign naming no namespaces is read from the whole path`() = runTest {
        val file = Path(temporaryDirectory("kwikibot-dump-source"), "odd@name.xml")
        SystemFileSystem.sink(file).buffered().use { it.writeString(DUMP) }
        try {
            PageSourceSpec.parse("dump:$file").pages(FakeWiki()).toList().size shouldBe 2
            shouldThrow<IllegalArgumentException> { PageSourceSpec.parse("dump:@0") }.message shouldBe
                "the 'dump' page source needs the path of a dump"
        } finally {
            SystemFileSystem.delete(file, mustExist = false)
        }
    }

    @Test
    fun `a release kept by a dump cache is a source of its pages named by the release`() = runTest {
        val shared = temporaryDirectory("kwikibot-public-dumps")
        val release = Path(shared, "other/mediawiki_content_current/testwiki/2026-11-01/xml/bzip2")
        SystemFileSystem.createDirectories(release)
        SystemFileSystem.sink(Path(release, "testwiki-2026-11-01-p1p2.xml")).buffered().use {
            it.writeString(DUMP)
        }
        SystemFileSystem.sink(Path(release, "SHA256SUMS")).buffered().use {
            it.writeString("${"0".repeat(64)}  testwiki-2026-11-01-p1p2.xml\n")
        }
        val cached = checkNotNull(DumpCache.open(release))
        val wiki = FakeWiki()

        PageSource.dump(cached).pages(wiki).toList().size shouldBe 2
        PageSource.dump(cached, setOf(14)).contents(wiki).toList().map { it.title.text } shouldBe
            listOf("Volcanoes")
        PageSource.dump(cached).version(wiki) shouldBe "testwiki-current-2026-11-01"
    }

    @Test
    fun `a wikidump source gives its pages' text and no release when there is no dump to read`() = runTest {
        val shared = temporaryDirectory("kwikibot-public-dumps")
        val release = Path(shared, "other/mediawiki_content_current/testwiki/2026-11-01/xml/bzip2")
        SystemFileSystem.createDirectories(release)
        SystemFileSystem.sink(Path(release, "testwiki-2026-11-01-p1p2.xml")).buffered().use {
            it.writeString(DUMP)
        }
        SystemFileSystem.sink(Path(release, "SHA256SUMS")).buffered().use {
            it.writeString("${"0".repeat(64)}  testwiki-2026-11-01-p1p2.xml\n")
        }
        val before = dumpCaches
        try {
            dumpCaches = { DumpCache(temporaryDirectory("kwikibot-dumps"), listOf(shared)) }
            val wiki = FakeWiki()
            val source = PageSourceSpec.parse("wikidump:@0").shouldBeInstanceOf<ContentPageSource>()

            source.contents(wiki).toList().map { it.text } shouldBe listOf("lava & ash")
            PageSourceSpec.parse("wikidump:otherwiki")
                .shouldBeInstanceOf<ContentPageSource>()
                .version(wiki) shouldBe null
            dumpCaches = { null }
            shouldThrow<IllegalStateException> { source.pages(wiki).toList() }.message shouldBe
                "no directory to keep dumps in: set ${DumpCache.CACHE_VARIABLE}"
        } finally {
            dumpCaches = before
        }
    }

    @Test
    fun `a source with text that cannot say which release it reads says nothing`() {
        val source =
            object : ContentPageSource {
                override fun pages(wiki: Wiki) = PageSource.titles(listOf("Volcano")).pages(wiki)

                override fun contents(wiki: Wiki) = PageSource.dump(Path("unread.xml")).contents(wiki)
            }

        source.version(FakeWiki()) shouldBe null
    }

    @Test
    fun `a wikidump date is a real day or neither a set nor a date`() {
        shouldThrow<IllegalArgumentException> { PageSourceSpec.parse("wikidump:enwiki/20261341") }
            .message shouldBe "'20261341' is neither a dump set nor a date"
        PageSourceSpec.parse("wikidump:enwiki//articles").shouldBeInstanceOf<ContentPageSource>()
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
        val REDIRECTS =
            """
            <mediawiki xmlns="http://www.mediawiki.org/xml/export-0.11/" version="0.11" xml:lang="en">
              <page>
                <title>Magma</title>
                <ns>0</ns>
                <id>3</id>
                <redirect title="Lava" />
                <revision>
                  <id>30</id>
                  <timestamp>2026-11-01T00:00:00Z</timestamp>
                  <text bytes="16" xml:space="preserve">#REDIRECT [[Lava]]</text>
                </revision>
              </page>
              <page>
                <title>Nowhere</title>
                <ns>0</ns>
                <id>4</id>
                <redirect title="&lt;bad&gt;" />
                <revision>
                  <id>40</id>
                  <timestamp>2026-11-01T00:00:00Z</timestamp>
                  <text bytes="17" xml:space="preserve">#REDIRECT [[&lt;bad&gt;]]</text>
                </revision>
              </page>
            </mediawiki>
            """
                .trimIndent()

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

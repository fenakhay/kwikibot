package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.model.dump.Bzip2Source
import com.fenakhay.kwikibot.client.model.dump.DumpFormatException
import com.fenakhay.kwikibot.client.model.dump.GzipSource
import com.fenakhay.kwikibot.client.model.dump.PageSplitter
import com.fenakhay.kwikibot.client.model.dump.parsePage
import com.fenakhay.kwikibot.client.temporaryDirectory
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.TitleCase
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.write

/** The reader that runs on every platform, on dumps made by the system's own compressors. */
class XmlDumpCommonTest {

    private fun source(bytes: ByteArray): Buffer = Buffer().apply { write(bytes) }

    private fun RawSource.text(): String = buffered().use { it.readString() }

    private fun file(name: String, bytes: ByteArray): Path {
        val path = Path(temporaryDirectory("kwikibot-dump"), name)
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
        return path
    }

    private fun titles(compression: Compression, bytes: ByteArray, namespaces: Set<Int> = emptySet()) =
        XmlDump.pages(source(bytes), namespaces, compression).map { it.title }.toList()

    @Test
    fun `bzip2 decodes to what was compressed and so do concatenated streams`() {
        Bzip2Source(source(DumpFixtures.bzip2)).text() shouldBe DumpFixtures.xml
        Bzip2Source(source(DumpFixtures.bzip2Streams)).text() shouldBe DumpFixtures.xml
    }

    @Test
    fun `gzip decodes to what was compressed and so do concatenated and stored members`() {
        GzipSource(source(DumpFixtures.gzip)).text() shouldBe DumpFixtures.xml
        GzipSource(source(DumpFixtures.gzipMembers)).text() shouldBe DumpFixtures.xml
        GzipSource(source(DumpFixtures.gzipStored)).text() shouldBe DumpFixtures.xml
    }

    @Test
    fun `a page says what the dump said`() {
        val pages = XmlDump.pages(source(DumpFixtures.xml.encodeToByteArray())).toList()

        pages.map { it.title } shouldBe listOf("Volcano", "Talk:Volcano", "Lava")
        val first = pages.first()
        first.namespace shouldBe 0
        first.pageId shouldBe 1L
        first.revisionId shouldBe 10L
        first.text shouldBe "<b>lava</b> café 🌋"
        first.contributor shouldBe "Someone"
        first.comment shouldBe "c & d"
        first.timestamp shouldBe Instant.parse("2026-10-01T12:00:00Z")
        first.isRedirect shouldBe false
        pages.last().isRedirect shouldBe true
        pages.last().redirectTarget shouldBe "Volcano & co"
        pages.last().text.length shouldBe 5000
    }

    @Test
    fun `a revision's model format minor flag parent sha1 and contributor id are read`() {
        val first = XmlDump.pages(source(DumpFixtures.xml.encodeToByteArray())).first()

        first.model shouldBe "wikitext"
        first.format shouldBe "text/x-wiki"
        first.isMinor shouldBe false
        first.parentId shouldBe 1L
        first.sha1 shouldBe "x"
        first.contributorId shouldBe 77L
        first.isTextDeleted shouldBe false
        first.isCommentDeleted shouldBe false
        first.isContributorDeleted shouldBe false
    }

    @Test
    fun `a dump's siteinfo is read from its start however it is compressed`() {
        for ([compression, bytes] in
            listOf(
                Compression.NONE to DumpFixtures.xml.encodeToByteArray(),
                Compression.BZIP2 to DumpFixtures.bzip2,
                Compression.BZIP2 to DumpFixtures.bzip2Streams,
                Compression.GZIP to DumpFixtures.gzip,
            )) {
            val info = XmlDump.siteInfo(source(bytes), compression)!!
            info.siteName shouldBe "Test"
            info.schemaVersion shouldBe "0.11"
            info.language shouldBe "en"
            info.namespaces shouldBe emptyList()
        }
    }

    @Test
    fun `a siteinfo's namespaces and case are read and make a namespace map`() {
        val xml =
            """
            <mediawiki xmlns="http://www.mediawiki.org/xml/export-0.11/" version="0.11" xml:lang="fr">
              <siteinfo>
                <sitename>Wiktionnaire</sitename>
                <dbname>frwiktionary</dbname>
                <base>https://fr.wiktionary.org/wiki/Wiktionnaire:Page_d%E2%80%99accueil</base>
                <generator>MediaWiki 1.48.0-wmf.1</generator>
                <case>case-sensitive</case>
                <namespaces>
                  <namespace key="-1" case="case-sensitive">Spécial</namespace>
                  <namespace key="0" case="case-sensitive" />
                  <namespace key="1" case="first-letter">Discussion</namespace>
                  <namespace key="10" case="odd">Modèle &amp; co</namespace>
                </namespaces>
              </siteinfo>
              <page><title>a</title><ns>0</ns><id>1</id><revision><id>2</id><text>x</text></revision></page>
            </mediawiki>
            """
                .trimIndent()

        val info = XmlDump.siteInfo(source(xml.encodeToByteArray()))!!

        info.siteName shouldBe "Wiktionnaire"
        info.dbName shouldBe "frwiktionary"
        info.base shouldBe "https://fr.wiktionary.org/wiki/Wiktionnaire:Page_d%E2%80%99accueil"
        info.generator shouldBe "MediaWiki 1.48.0-wmf.1"
        info.case shouldBe TitleCase.CASE_SENSITIVE
        info.language shouldBe "fr"
        info.namespaces.map { it.key } shouldBe listOf(-1, 0, 1, 10)
        info.namespaces.map { it.name } shouldBe listOf("Spécial", "", "Discussion", "Modèle & co")
        info.namespaces.map { it.case } shouldBe
            listOf(TitleCase.CASE_SENSITIVE, TitleCase.CASE_SENSITIVE, TitleCase.FIRST_LETTER, null)
        info.namespaceMap.byPrefix("discussion")?.id shouldBe Namespace(1)
        info.namespaceMap[Namespace(10)]?.case shouldBe TitleCase.CASE_SENSITIVE
        info shouldBe XmlDump.siteInfo(source(xml.encodeToByteArray()))
    }

    @Test
    fun `a dump file's siteinfo is read without reading its pages`() {
        if (!filesAvailable()) return
        XmlDump.siteInfo(file("site.xml.bz2", DumpFixtures.bzip2))?.siteName shouldBe "Test"
        XmlDump.siteInfo(file("site.xml.gz", DumpFixtures.gzip))?.siteName shouldBe "Test"
    }

    @Test
    fun `namespaces are filtered as the dump is read`() {
        titles(Compression.BZIP2, DumpFixtures.bzip2, setOf(1)) shouldBe listOf("Talk:Volcano")
        titles(Compression.GZIP, DumpFixtures.gzip, setOf(0)) shouldBe listOf("Volcano", "Lava")
    }

    @Test
    fun `a dump cut short yields what it held and then says so`() {
        val xml = DumpFixtures.xml.encodeToByteArray()
        val cut = xml.copyOf(xml.size / 2)
        val pages = mutableListOf<String>()

        val failure =
            assertFailsWith<DumpFormatException> {
                XmlDump.pages(source(cut)).forEach { pages += it.title }
            }

        failure.code shouldBe DumpFormatException.Code.UNEXPECTED_EOF
        pages shouldBe listOf("Volcano", "Talk:Volcano")

        for (compressed in
            listOf(DumpFixtures.bzip2 to Compression.BZIP2, DumpFixtures.gzip to Compression.GZIP)) {
            val [bytes, compression] = compressed
            assertFailsWith<DumpFormatException> { titles(compression, bytes.copyOf(bytes.size - 3)) }
                .code shouldBe DumpFormatException.Code.UNEXPECTED_EOF
        }
    }

    @Test
    fun `damaged data fails and never hangs`() {
        val damaged = { bytes: ByteArray, at: Int ->
            bytes.copyOf().also { it[at] = (it[at].toInt() xor 0x55).toByte() }
        }
        for (at in DumpFixtures.bzip2.indices.step(7)) {
            assertFailsWith<DumpFormatException> {
                Bzip2Source(source(damaged(DumpFixtures.bzip2, at))).text()
            }
        }
        for (at in DumpFixtures.gzip.indices.step(7)) {
            val _ = runCatching { GzipSource(source(damaged(DumpFixtures.gzip, at))).text() }
        }
        assertFailsWith<DumpFormatException> { Bzip2Source(source("not bzip2".encodeToByteArray())).text() }
        assertFailsWith<DumpFormatException> { GzipSource(source("not gzip!!".encodeToByteArray())).text() }
    }

    @Test
    fun `a dtd and an entity nobody defined are refused`() {
        val dtd = """<!DOCTYPE foo [<!ENTITY x "y">]><mediawiki></mediawiki>""".encodeToByteArray()
        val entity =
            "<mediawiki><page><title>&x;</title><ns>0</ns><revision><id>1</id></revision></page></mediawiki>"
                .encodeToByteArray()

        assertFailsWith<DumpFormatException> { XmlDump.pages(source(dtd)).toList() }.code shouldBe
            DumpFormatException.Code.BAD_DATA
        assertFailsWith<DumpFormatException> { XmlDump.pages(source(entity)).toList() }.code shouldBe
            DumpFormatException.Code.BAD_DATA
    }

    private val history =
        """
        <mediawiki><siteinfo><sitename>T</sitename></siteinfo>
        <page><title>A</title><ns>0</ns><id>1</id><redirect title="B" />
        <revision><id>2</id><contributor><username>U</username><id>9</id></contributor><text>one</text></revision>
        <revision><id>3</id><parentid>2</parentid><text>two</text></revision>
        <upload><filename>x.png</filename></upload>
        <revision><id>4</id><parentid>3</parentid><text>three</text></revision>
        </page>
        <page><title>Talk:A</title><ns>1</ns><id>5</id>
        <revision><id>6</id><text>talk one</text></revision>
        <revision><id>7</id><text>talk two</text></revision>
        </page>
        <page><title>Empty</title><ns>0</ns><id>8</id></page>
        <page><title>C</title><ns>0</ns><id>9</id><revision><id>10</id><text>only</text></revision></page>
        </mediawiki>
        """
            .trimIndent()
            .encodeToByteArray()

    private fun revisionIds(revisions: DumpRevisions, namespaces: Set<Int> = emptySet()) =
        XmlDump.pages(source(history), namespaces, revisions = revisions).map { it.revisionId }.toList()

    @Test
    fun `a history dump gives the latest revision unless the first or every one is asked for`() {
        XmlDump.pages(source(history)).map { it.revisionId }.toList() shouldBe listOf(4L, 7L, 0L, 10L)
        revisionIds(DumpRevisions.LATEST) shouldBe listOf(4L, 7L, 0L, 10L)
        revisionIds(DumpRevisions.FIRST) shouldBe listOf(2L, 6L, 0L, 10L)
        revisionIds(DumpRevisions.ALL) shouldBe listOf(2L, 3L, 4L, 6L, 7L, 0L, 10L)
    }

    @Test
    fun `each revision carries its page's title namespace id and redirect and only its own fields`() {
        val all = XmlDump.pages(source(history), revisions = DumpRevisions.ALL).toList()

        all.take(3).map { it.text } shouldBe listOf("one", "two", "three")
        all.take(3).forEach {
            it.title shouldBe "A"
            it.pageId shouldBe 1L
            it.redirectTarget shouldBe "B"
        }
        all[0].contributor shouldBe "U"
        all[0].contributorId shouldBe 9L
        all[1].contributor shouldBe null
        all[1].parentId shouldBe 2L
        all[3].namespace shouldBe 1

        val latest = XmlDump.pages(source(history), revisions = DumpRevisions.LATEST).first()
        latest.text shouldBe "three"
        latest.redirectTarget shouldBe "B"
        latest.contributor shouldBe null
    }

    @Test
    fun `revisions of a page in a namespace not asked for are passed over`() {
        revisionIds(DumpRevisions.ALL, setOf(1)) shouldBe listOf(6L, 7L)
        revisionIds(DumpRevisions.LATEST, setOf(0)) shouldBe listOf(4L, 0L, 10L)
        revisionIds(DumpRevisions.FIRST, setOf(1)) shouldBe listOf(6L)
    }

    @Test
    fun `every revision mode reads the same whatever size the pieces arrive in`() {
        for (revisions in DumpRevisions.entries) {
            val whole = revisionIds(revisions)
            for (size in listOf(1, 2, 7, 64)) {
                val splitter = PageSplitter(revisions = revisions)
                val ids = ArrayList<Long>()
                history.toList().chunked(size).forEach { chunk ->
                    val bytes = chunk.toByteArray()
                    splitter.feed(bytes, bytes.size) { page ->
                        parsePage(page, emptySet())?.let { ids += it.revisionId }
                    }
                }
                splitter.finish()
                ids shouldBe whole
            }
        }
    }

    @Test
    fun `files are read by what their name says at any number of workers`() = runTest {
        if (!filesAvailable()) return@runTest
        val files =
            listOf(
                file("dump.xml", DumpFixtures.xml.encodeToByteArray()),
                file("dump.xml.gz", DumpFixtures.gzip),
                file("dump.xml.bz2", DumpFixtures.bzip2),
                file("multi.xml.bz2", DumpFixtures.bzip2Streams),
            )
        val expected = listOf("Volcano", "Talk:Volcano", "Lava")

        for (path in files) {
            XmlDump.pages(path).map { it.title }.toList() shouldBe expected
            for (workers in listOf(1, 2, 8)) {
                XmlDump.flow(path, workers = workers).toList().map { it.title } shouldBe expected

                val lock = Mutex()
                val seen = mutableListOf<String>()
                XmlDump.scan(path, workers = workers) { page -> lock.withLock { seen += page.title } }
                seen.sorted() shouldBe expected.sorted()
            }
        }
    }

    @Test
    fun `every revision mode reads a history file the same at any number of workers`() = runTest {
        if (!filesAvailable()) return@runTest
        val path = file("history.xml", history)

        for (revisions in DumpRevisions.entries) {
            val expected = XmlDump.pages(path, revisions = revisions).map { it.revisionId }.toList()
            for (workers in listOf(1, 2, 8)) {
                XmlDump.flow(path, workers = workers, revisions = revisions).toList().map {
                    it.revisionId
                } shouldBe expected

                val lock = Mutex()
                val seen = mutableListOf<Long>()
                XmlDump.scan(path, workers = workers, revisions = revisions) { page ->
                    lock.withLock { seen += page.revisionId }
                }
                seen.sorted() shouldBe expected.sorted()
            }
        }
    }

    @Test
    fun `a parallel read of a damaged or cut file fails and says why`() = runTest {
        if (!filesAvailable()) return@runTest
        val bytes = DumpFixtures.bzip2

        assertFailsWith<DumpFormatException> {
                XmlDump.flow(file("cut.xml.bz2", bytes.copyOf(bytes.size - 12)), workers = 4).toList()
            }
            .code shouldBe DumpFormatException.Code.UNEXPECTED_EOF
        val damaged =
            bytes.copyOf().also { it[bytes.size / 2] = (it[bytes.size / 2].toInt() xor 0x55).toByte() }
        assertFailsWith<DumpFormatException> {
            XmlDump.flow(file("bad.xml.bz2", damaged), workers = 4).toList()
        }
        assertFailsWith<DumpFormatException> {
            XmlDump.flow(file("not.xml.bz2", "not bzip2 at all".encodeToByteArray()), workers = 4).toList()
        }
    }

    @Test
    fun `a scan needs a worker and the first failure in a worker ends it`() = runTest {
        if (!filesAvailable()) return@runTest
        val path = file("dump.xml", DumpFixtures.xml.encodeToByteArray())

        assertFailsWith<IllegalArgumentException> { XmlDump.scan(path, workers = 0) {} }
        assertFailsWith<IllegalArgumentException> { XmlDump.flow(path, workers = 0) }
        assertFailsWith<IllegalArgumentException> { XmlDump.flow(path, path, listOf("A"), workers = 0) }
            .message shouldBe "a flow needs at least one worker"
        assertFailsWith<IllegalStateException> { XmlDump.scan(path, workers = 2) { error("stop") } }
    }

    @Test
    fun `a scan told no number of workers reads every page`() = runTest {
        if (!filesAvailable()) return@runTest
        val path = file("dump.xml", DumpFixtures.xml.encodeToByteArray())
        val lock = Mutex()
        var scanned = 0

        XmlDump.scan(path) { lock.withLock { scanned++ } }

        scanned shouldBe XmlDump.pages(path).count()
    }

    private fun multistream(
        index: ByteArray = DumpFixtures.multistreamIndexBzip2,
        name: String = "index.txt.bz2",
    ) = file("ms-multistream.xml.bz2", DumpFixtures.multistream) to file("ms-$name", index)

    @Test
    fun `a multistream dump gives the pages asked for by title in its own order`() {
        if (!filesAvailable()) return
        val [dump, index] = multistream()

        XmlDump.pages(dump, index, titles = listOf("Zed", "talk:a_b", "lava", "Nowhere", "C:d"))
            .map {
                it.title
            }
            .toList() shouldBe listOf("Talk:A b", "C:d", "Lava", "Zed")
        XmlDump.pages(dump, index).toList() shouldBe emptyList()
    }

    @Test
    fun `a multistream dump gives the pages asked for by id and each page once`() {
        if (!filesAvailable()) return
        val [dump, index] = multistream()

        XmlDump.pages(dump, index, pageIds = listOf(6L, 1L, 99L)).map { it.pageId }.toList() shouldBe
            listOf(1L, 6L)
        XmlDump.pages(dump, index, titles = listOf("A b", "Lava"), pageIds = listOf(1L, 4L, 5L))
            .map { it.pageId }
            .toList() shouldBe listOf(1L, 4L, 5L)
        val page = XmlDump.pages(dump, index, pageIds = listOf(5L)).single()
        page.title shouldBe "Talk:Lava"
        page.namespace shouldBe 1
        page.text shouldBe "Talk:Lava text"
    }

    @Test
    fun `a multistream lookup reads a plain index and gives the same at any number of workers`() = runTest {
        if (!filesAvailable()) return@runTest
        val [dump, index] = multistream()
        val [_, plain] = multistream(DumpFixtures.multistreamIndex.encodeToByteArray(), "index.txt")
        val wanted = listOf("Zed", "A b", "Talk:Lava")
        val expected = XmlDump.pages(dump, index, titles = wanted).map { it.pageId }.toList()

        expected shouldBe listOf(1L, 5L, 6L)
        XmlDump.pages(dump, plain, titles = wanted).map { it.pageId }.toList() shouldBe expected
        for (workers in listOf(1, 2, 8)) {
            XmlDump.flow(dump, index, titles = wanted, workers = workers).toList().map { it.pageId } shouldBe
                expected
            XmlDump.flow(dump, plain, pageIds = listOf(1L, 5L, 6L), workers = workers).toList().map {
                it.pageId
            } shouldBe expected
        }
    }

    private fun filesAvailable(): Boolean = runCatching { temporaryDirectory("kwikibot-dump") }.isSuccess
}

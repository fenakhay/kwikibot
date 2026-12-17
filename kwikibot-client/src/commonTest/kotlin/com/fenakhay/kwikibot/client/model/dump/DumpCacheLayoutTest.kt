package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.filesUnder
import com.fenakhay.kwikibot.client.model.DumpFixtures
import com.fenakhay.kwikibot.client.temporaryDirectory
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.time.Clock
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.kotlincrypto.hash.sha1.SHA1
import org.kotlincrypto.hash.sha2.SHA256

/**
 * Where a [DumpCache] keeps legacy dumps, what it makes of directories it did not write, and its defaults.
 */
class DumpCacheLayoutTest {

    private val date = LocalDate(2026, 11, 1)

    private val served = mutableMapOf<String, ByteArray>()

    private var requests = 0

    private val articlesName = "w-20261101-pages-articles.xml"

    private val streamName = "w-20261101-pages-articles-multistream.xml.bz2"

    private val indexName = "w-20261101-pages-articles-multistream-index.txt.bz2"

    private val articles =
        ("<mediawiki><siteinfo><sitename>Test</sitename></siteinfo><page><title>Volcano</title><ns>0</ns>" +
                "<id>1</id><revision><id>10</id><text>lava</text></revision></page></mediawiki>")
            .encodeToByteArray()

    @Test
    fun `a legacy release keeps its articles and its multistream dump in one directory`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())

        val plain = cache.fetch(legacy(DumpSet.Legacy.ARTICLES, articlesName to articles), dumps())
        val multistream =
            cache.fetch(
                legacy(
                    DumpSet.Legacy.MULTISTREAM,
                    streamName to DumpFixtures.multistream,
                    indexName to DumpFixtures.multistreamIndexBzip2,
                ),
                dumps(),
            )

        plain.directory shouldBe multistream.directory
        plain.directory.toString() shouldEndWith Path("w", "20261101").toString()
        plain.index.shouldBeNull()
        multistream.index.shouldNotBeNull().name shouldBe indexName
        multistream.files.map { it.name } shouldBe listOf(streamName)
        cache.list().map { it.set } shouldBe listOf(DumpSet.Legacy.ARTICLES, DumpSet.Legacy.MULTISTREAM)
        cache.find("w", DumpSet.Legacy.ARTICLES).shouldNotBeNull().flow().toList().single().text shouldBe
            "lava"
        multistream.lookup(titles = listOf("Zed")).toList().single().title shouldBe "Zed"
        shouldThrow<UnsupportedOperationException> { plain.lookup(titles = listOf("Volcano")) }

        cache.remove(plain)

        cache.list().single().set shouldBe DumpSet.Legacy.MULTISTREAM
        filesUnder(cache.root).map { it.name }.sorted() shouldBe
            listOf(".kwikibot.json", indexName, streamName)
    }

    @Test
    fun `a legacy release in a read-only directory counts once its job is done and is only reported`() =
        runTest {
            val shared = temporaryDirectory("public")
            val directory = Path(shared, "w", "20261101")
            SystemFileSystem.createDirectories(directory)
            write(Path(directory, articlesName), articles)
            val cache = DumpCache(temporaryDirectory("dumps"), listOf(shared))

            write(Path(directory, "dumpstatus.json"), status("in-progress").encodeToByteArray())
            cache.find("w", DumpSet.Legacy.ARTICLES).shouldBeNull()
            write(Path(directory, "dumpstatus.json"), "{not json".encodeToByteArray())
            cache.find("w", DumpSet.Legacy.ARTICLES).shouldBeNull()
            write(Path(directory, "dumpstatus.json"), status("done").encodeToByteArray())
            val dump = cache.find("w", DumpSet.Legacy.ARTICLES).shouldNotBeNull()
            write(Path(directory, articlesName), articles.copyOf().also { it[1] = 'X'.code.toByte() })

            dump.isReadOnly shouldBe true
            cache.verify(dump) shouldBe listOf(articlesName)
            sizeOf(Path(directory, articlesName)) shouldBe articles.size.toLong()
            shouldThrow<IllegalArgumentException> { cache.remove(dump) }
        }

    @Test
    fun `a release's own directory is opened where it is and any other directory is not`() = runTest {
        val mirror = temporaryDirectory("mirror")
        val legacyDirectory = Path(mirror, "w", "20261101")
        SystemFileSystem.createDirectories(legacyDirectory)
        write(Path(legacyDirectory, articlesName), articles)
        write(Path(legacyDirectory, "dumpstatus.json"), status("done").encodeToByteArray())
        val export = Path(mirror, "other/mediawiki_content_history/w/2026-11-01/xml/bzip2")
        SystemFileSystem.createDirectories(export)
        write(Path(export, "w-2026-11-01-p1p1.xml"), articles)
        write(
            Path(export, "SHA256SUMS"),
            "${SHA256().digest(articles).toHexString()}  w-2026-11-01-p1p1.xml\n".encodeToByteArray(),
        )

        val legacy = DumpCache.open(legacyDirectory).shouldNotBeNull()
        val history = DumpCache.open(export).shouldNotBeNull()

        listOf(legacy.wiki, legacy.set, legacy.date, legacy.isReadOnly) shouldBe
            listOf("w", DumpSet.Legacy.ARTICLES, date, true)
        listOf(history.set, history.date) shouldBe listOf(DumpSet.Export.HISTORY, date)
        history.flow().toList().single().text shouldBe "lava"
        for (other in
            listOf(
                mirror,
                Path(mirror, "w"),
                Path(mirror, "other/mediawiki_content_history/w/2026-11-01"),
                Path(mirror, "nowhere"),
                Path(legacyDirectory, articlesName),
            )) {
            DumpCache.open(other).shouldBeNull()
        }
        SystemFileSystem.createDirectories(Path(mirror, "other/elsewhere/w/2026-11-01/xml/bzip2"))
        DumpCache.open(Path(mirror, "other/elsewhere/w/2026-11-01/xml/bzip2")).shouldBeNull()
        SystemFileSystem.createDirectories(Path(mirror, "W!/20261101"))
        DumpCache.open(Path(mirror, "W!/20261101")).shouldBeNull()
    }

    @Test
    fun `an export whose sums cannot be read is not a release`() = runTest {
        val shared = temporaryDirectory("public")
        val directory = Path(shared, "other/mediawiki_content_current/w/2026-11-01/xml/bzip2")
        SystemFileSystem.createDirectories(directory)
        write(Path(directory, "SHA256SUMS"), "not a sum\n".encodeToByteArray())

        DumpCache(temporaryDirectory("dumps"), listOf(shared)).find("w").shouldBeNull()
    }

    @Test
    fun `what the cache did not write is passed over`() = runTest {
        val root = temporaryDirectory("dumps")
        val cache = DumpCache(root, emptyList())
        cache.fetch(legacy(DumpSet.Legacy.ARTICLES, articlesName to articles), dumps())
        for (junk in listOf("other/mediawiki_content_current/Not-A-Wiki/2026-11-01", "Not-A-Wiki/20261101")) {
            SystemFileSystem.createDirectories(Path(root, junk))
        }
        SystemFileSystem.createDirectories(Path(root, "other/mediawiki_content_current/v/latest"))
        SystemFileSystem.createDirectories(Path(root, "x/notadate"))
        write(Path(root, "stray.txt"), "kept".encodeToByteArray())
        val garbled = Path(root, "y", "20261101")
        SystemFileSystem.createDirectories(garbled)
        val manifests =
            listOf(
                "not json",
                """{"sets": 3}""",
                """{"sets": {"articles": 3}}""",
                """{"sets": {"articles": {"files": 3}}}""",
                """{"sets": {"articles": {"files": {"..up": {"checksum": "sha1:00"}, """ +
                    """"a.xml": {}, "b.xml": 4}}}}""",
            )

        for (manifest in manifests) {
            write(Path(garbled, ".kwikibot.json"), manifest.encodeToByteArray())

            cache.list().map { it.wiki } shouldBe listOf("w")
        }
        cache.find("w", DumpSet.Legacy.ARTICLES, LocalDate(2026, 12, 1)).shouldBeNull()
        cache.find("v").shouldBeNull()
    }

    @Test
    fun `the usual cache is where the environment says`() {
        fun at(vararg variables: Pair<String, String>): String? =
            DumpCache.defaultIn(variables.toMap()::get, emptyList())?.root?.toString()
        fun under(base: String, vararg parts: String): String =
            Path(base, *parts, "kwikibot", "dumps").toString()

        at(DumpCache.CACHE_VARIABLE to "/srv/dumps") shouldBe Path("/srv/dumps").toString()
        at(DumpCache.CACHE_VARIABLE to " ", "XDG_CACHE_HOME" to "/x") shouldBe under("/x")
        at("XDG_CACHE_HOME" to "", "LOCALAPPDATA" to "/l") shouldBe under("/l")
        at("LOCALAPPDATA" to "", "HOME" to "/h") shouldBe under("/h", ".cache")
        at("USERPROFILE" to "/u") shouldBe under("/u", ".cache")
        at("HOME" to "") shouldBe null
        at() shouldBe null
        at("TOOL_DATA_DIR" to "/data/project/bot").orEmpty() shouldEndWith "kwikibot-dumps"
        val public = temporaryDirectory("public")
        DumpCache.defaultIn({ null }, listOf(public)).shouldNotBeNull().readOnlyRoots shouldBe listOf(public)
    }

    @Test
    fun `a release whose sizes are not known is fetched and checked file by file`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val name = "w-2026-11-01-p1p1.xml"
        served[name] = articles
        val file = DumpFile(name, null, sha256 = SHA256().digest(articles).toHexString())
        val heard = mutableListOf<DumpProgress>()
        val checked = mutableListOf<DumpProgress>()

        val dump =
            cache.fetch(DumpRelease("w", DumpSet.Export.CURRENT, date, listOf(file)), dumps(), heard::add)

        heard.last().totalBytes.shouldBeNull()
        cache.verify(dump, checked::add) shouldBe emptyList()
        checked.single().totalBytes.shouldBeNull()
        checked.single().bytes shouldBe articles.size.toLong()
        dump.size shouldBe articles.size.toLong()
    }

    @Test
    fun `the newest on disk is given when the server has none and nothing anywhere is refused`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val nothing =
            WikimediaDumps(
                HttpClient(MockEngine { respond("", HttpStatusCode.NotFound) }),
                UserAgent("TestBot", "1.0", "https://example.org"),
                RetryPolicy.NONE,
            )

        shouldThrow<IllegalStateException> { cache.fetchLatest("w", nothing, DumpSet.Legacy.ARTICLES) }
        cache.fetch(legacy(DumpSet.Legacy.ARTICLES, articlesName to articles), dumps())

        cache.fetchLatest("w", nothing, DumpSet.Legacy.ARTICLES).date shouldBe date
    }

    @Test
    fun `a release being fetched is not pruned and a file of the wrong size is fetched again`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val older =
            legacy(
                DumpSet.Legacy.ARTICLES,
                "w-20261001-pages-articles.xml" to articles,
                on = LocalDate(2026, 10, 1),
            )
        cache.fetch(older, dumps())
        val newer = cache.fetch(legacy(DumpSet.Legacy.ARTICLES, articlesName to articles), dumps())
        val lock = DumpLock.pathOf(newer.directory, newer.set)
        write(lock, """{"token": "other", "heartbeat": "${Clock.System.now()}"}""".encodeToByteArray())

        cache.prune(keep = 0, dryRun = true).map { it.date } shouldBe listOf(LocalDate(2026, 10, 1))
        SystemFileSystem.delete(lock)
        write(newer.files.single(), "short".encodeToByteArray())
        newer.missing shouldBe listOf(articlesName)
        requests = 0

        cache.fetch(legacy(DumpSet.Legacy.ARTICLES, articlesName to articles), dumps()).isComplete shouldBe
            true
        requests shouldBe 1
    }

    private fun dumps(): WikimediaDumps =
        WikimediaDumps(
            HttpClient(
                MockEngine { request ->
                    requests++
                    val body = served[request.url.encodedPath.substringAfterLast('/')]
                    if (body == null) respond("", HttpStatusCode.NotFound)
                    else respond(body, HttpStatusCode.OK)
                }
            ),
            UserAgent("TestBot", "1.0", "https://example.org"),
            RetryPolicy.NONE,
        )

    private fun legacy(
        set: DumpSet.Legacy,
        vararg files: Pair<String, ByteArray>,
        on: LocalDate = date,
    ): DumpRelease {
        files.forEach { [name, body] -> served[name] = body }
        val listed = files.map { [name, body] ->
            DumpFile(name, body.size.toLong(), sha1 = SHA1().digest(body).toHexString())
        }
        return DumpRelease("w", set, on, Catalog.ordered(listed))
    }

    private fun status(state: String): String =
        """{"jobs": {"articlesdump": {"status": "$state", "files": {"$articlesName": """ +
            """{"size": ${articles.size}, "sha1": "${SHA1().digest(articles).toHexString()}"}}}}}"""

    private fun write(path: Path, bytes: ByteArray) {
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
    }
}

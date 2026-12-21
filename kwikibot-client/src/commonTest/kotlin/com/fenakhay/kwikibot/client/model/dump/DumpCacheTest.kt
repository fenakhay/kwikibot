package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.filesUnder
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.temporaryDirectory
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.kotlincrypto.hash.sha2.SHA256

class DumpCacheTest {

    private val date = LocalDate(2026, 11, 1)

    private val first = page(1, 10, "Volcano", "lava")

    private val second = page(2, 20, "Ash", "dust")

    private val asked = mutableListOf<HttpRequestData>()

    private var refuse = emptySet<String>()

    private val served = mutableMapOf<String, ByteArray>()

    @Test
    fun `a release is fetched where the server keeps it and fetching it again asks for nothing`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val release = release("w-2026-11-01-p1p1.xml" to dump(first), "w-2026-11-01-p2p2.xml" to dump(second))
        val heard = mutableListOf<DumpProgress>()

        val dump = cache.fetch(release, dumps(), heard::add)

        dump.isComplete shouldBe true
        dump.directory.toString() shouldContain
            Path("other", "mediawiki_content_current", "w", "2026-11-01", "xml", "bzip2").toString()
        dump.flow().toList().map { it.title } shouldBe listOf("Volcano", "Ash")
        dump.siteInfo().shouldNotBeNull().siteName shouldBe "Test"
        heard.last().filesDone shouldBe 2
        readSmall(Path(dump.directory, "SHA256SUMS")).orEmpty() shouldContain "w-2026-11-01-p1p1.xml"
        cache.list().single().wiki shouldBe "w"
        cache.find("w").shouldNotBeNull().date shouldBe date
        asked.clear()
        cache.fetch(release, dumps()).isComplete shouldBe true
        asked.shouldBeEmpty()
    }

    @Test
    fun `one file failing leaves the others and fetching again gets only what is missing`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val release = release("w-2026-11-01-p1p1.xml" to dump(first), "w-2026-11-01-p2p2.xml" to dump(second))
        refuse = setOf("w-2026-11-01-p2p2.xml")

        shouldThrow<WikiError.Transport.Refused> { cache.fetch(release, dumps()) }

        val partial = cache.list().single()
        partial.missing shouldBe listOf("w-2026-11-01-p2p2.xml")
        shouldThrow<IllegalStateException> { partial.flow() }
        cache.find("w").shouldBeNull()
        refuse = emptySet()
        asked.clear()
        cache.fetch(release, dumps()).isComplete shouldBe true
        asked.map { it.url.encodedPath.substringAfterLast('/') } shouldBe listOf("w-2026-11-01-p2p2.xml")
    }

    @Test
    fun `a file republished with another sum is fetched again`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        cache.fetch(release("w-2026-11-01-p1p1.xml" to dump(first)), dumps())
        val changed = dump(page(1, 11, "Volcano", "magma"))
        asked.clear()

        val dump = cache.fetch(release("w-2026-11-01-p1p1.xml" to changed), dumps())

        asked.size shouldBe 1
        dump.flow().toList().single().text shouldBe "magma"
    }

    @Test
    fun `a release complete in a read-only directory is read there and nothing is downloaded`() = runTest {
        val shared = temporaryDirectory("public")
        val release = release("w-2026-11-01-p1p1.xml" to dump(first))
        val directory = Path(shared, release.directory)
        SystemFileSystem.createDirectories(directory)
        write(Path(directory, "w-2026-11-01-p1p1.xml"), served.values.single())
        write(
            Path(directory, "SHA256SUMS"),
            "${release.files.single().sha256}  w-2026-11-01-p1p1.xml\n".encodeToByteArray(),
        )
        val cache = DumpCache(temporaryDirectory("dumps"), listOf(shared))

        val dump = cache.fetch(release, dumps())

        asked.shouldBeEmpty()
        dump.isReadOnly shouldBe true
        cache.find("w").shouldNotBeNull().directory shouldBe directory
        cache.list().shouldBeEmpty()
        shouldThrow<IllegalArgumentException> { cache.remove(dump) }
    }

    @Test
    fun `a release another process is fetching is refused and one it left behind is taken over`() = runTest {
        var now = Instant.parse("2026-12-17T20:00:00Z")
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        cache.clock =
            object : Clock {
                override fun now(): Instant = now
            }
        val release = release("w-2026-11-01-p1p1.xml" to dump(first))
        val lock = DumpLock.pathOf(Path(cache.root, release.directory), release.set)
        SystemFileSystem.createDirectories(lock.parent!!)
        write(lock, """{"token": "other", "heartbeat": "$now"}""".encodeToByteArray())

        shouldThrow<IllegalStateException> { cache.fetch(release, dumps()) }.message.orEmpty() shouldContain
            "another process"
        now += 3.minutes
        cache.fetch(release, dumps()).isComplete shouldBe true
        sizeOf(lock).shouldBeNull()
    }

    @Test
    fun `a corrupt file is found and removed from the cache`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val dump = cache.fetch(release("w-2026-11-01-p1p1.xml" to dump(first)), dumps())
        val file = dump.files.single()
        val bytes = readBytes(file).also { it[it.size - 3] = 'X'.code.toByte() }
        write(file, bytes)

        cache.verify(dump) shouldBe listOf("w-2026-11-01-p1p1.xml")

        sizeOf(file).shouldBeNull()
        dump.isComplete shouldBe false
    }

    @Test
    fun `removing a release leaves what the cache did not write and pruning keeps the newest`() = runTest {
        val root = temporaryDirectory("dumps")
        val cache = DumpCache(root, emptyList())
        val older =
            cache.fetch(release("w-2026-10-01-p1p1.xml" to dump(first), on = LocalDate(2026, 10, 1)), dumps())
        cache.fetch(release("w-2026-11-01-p1p1.xml" to dump(second)), dumps())
        write(Path(older.directory, "mine.txt"), "kept".encodeToByteArray())

        cache.prune(keep = 1, dryRun = true).map { it.date } shouldBe listOf(LocalDate(2026, 10, 1))
        cache.list().size shouldBe 2
        cache.prune(keep = 1).single().date shouldBe LocalDate(2026, 10, 1)

        filesUnder(root).map { it.name }.sorted() shouldBe
            listOf(".kwikibot.json", "SHA256SUMS", "mine.txt", "w-2026-11-01-p1p1.xml")
        cache.list().single().date shouldBe date
        cache.prune(keep = 1, maxBytes = 0).single().date shouldBe date
    }

    @Test
    fun `a page whose history is split over files is read once for its latest revision`() = runTest {
        val directory = temporaryDirectory("split")
        val names = listOf("w-2026-11-01-p1p1.xml", "w-2026-11-01-p5r50r50.xml", "w-2026-11-01-p5r51r51.xml")
        val bodies = listOf(dump(first), dump(page(5, 50, "Big", "old")), dump(page(5, 51, "Big", "new")))
        names.zip(bodies).forEach { [name, body] -> write(Path(directory, name), body) }
        val dump =
            CachedDump(
                "w",
                DumpSet.Export.HISTORY,
                date,
                directory,
                false,
                names.map { DumpFile(it, null, "0".repeat(64)) },
            )

        dump.flow().toList().map { it.text } shouldBe listOf("lava", "new")
        dump.flow(revisions = DumpRevisions.FIRST).toList().map { it.text } shouldBe listOf("lava", "old")
        dump.flow(revisions = DumpRevisions.ALL).toList().map { it.text } shouldBe
            listOf("lava", "old", "new")
        shouldThrow<UnsupportedOperationException> { dump.lookup(titles = listOf("Big")) }
    }

    @Test
    fun `a fetch that needs more room than the disk has is refused before downloading`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val huge = DumpFile("w-2026-11-01-p1p1.xml", Long.MAX_VALUE / 2, sha256 = "0".repeat(64))

        shouldThrow<IllegalStateException> {
                cache.fetch(DumpRelease("w", DumpSet.Export.CURRENT, date, listOf(huge)), dumps())
            }
            .message
            .orEmpty() shouldContain "free"
        asked.shouldBeEmpty()
    }

    private fun dumps(): WikimediaDumps =
        WikimediaDumps(
            HttpClient(
                MockEngine { request ->
                    asked += request
                    val name = request.url.encodedPath.substringAfterLast('/')
                    val body = served[name]
                    if (body == null || name in refuse) respond("", HttpStatusCode.Forbidden)
                    else respond(body, HttpStatusCode.OK)
                }
            ),
            UserAgent("TestBot", "1.0", "https://example.org"),
            RetryPolicy.NONE,
        )

    private fun release(vararg files: Pair<String, ByteArray>, on: LocalDate = date): DumpRelease {
        files.forEach { [name, body] -> served[name] = body }
        val listed = files.map { [name, body] ->
            DumpFile(name, body.size.toLong(), sha256 = SHA256().digest(body).toHexString())
        }
        return DumpRelease("w", DumpSet.Export.CURRENT, on, listed)
    }

    private fun write(path: Path, bytes: ByteArray) {
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
    }

    private fun page(id: Int, revision: Int, title: String, text: String): String =
        "<page><title>$title</title><ns>0</ns><id>$id</id><revision><id>$revision</id>" +
            "<timestamp>2026-10-01T12:00:00Z</timestamp><text xml:space=\"preserve\">$text</text></revision></page>"

    private fun dump(vararg pages: String): ByteArray =
        ("<mediawiki xmlns=\"http://www.mediawiki.org/xml/export-0.11/\" version=\"0.11\" xml:lang=\"en\">" +
                "<siteinfo><sitename>Test</sitename><dbname>w</dbname></siteinfo>" +
                pages.joinToString("") +
                "</mediawiki>")
            .encodeToByteArray()
}

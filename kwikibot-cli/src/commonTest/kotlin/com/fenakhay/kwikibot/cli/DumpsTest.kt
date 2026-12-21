package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.client.model.dump.DumpCache
import com.github.ajalt.clikt.command.test
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Clock
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import org.kotlincrypto.hash.sha1.SHA1
import org.kotlincrypto.hash.sha2.SHA256

/** What `kwikibot dump` does, against a dump server that has a few small releases of a few wikis. */
class DumpsTest {

    private val body =
        ("<mediawiki xmlns=\"http://www.mediawiki.org/xml/export-0.11/\" version=\"0.11\" xml:lang=\"en\">" +
                "<siteinfo><sitename>Test</sitename></siteinfo>" +
                "<page><title>Volcano</title><ns>0</ns><id>1</id>" +
                "<revision><id>10</id><text xml:space=\"preserve\">lava</text></revision></page></mediawiki>")
            .encodeToByteArray()

    private val file = "w-2026-11-01-p1p1.xml"

    private val legacy = "w-20261101-pages-articles.xml"

    private val base = "/other/mediawiki_content_current/w"

    private val root = temporaryDirectory("kwikibot-dump-cli")

    private var shared = emptyList<Path>()

    private var toolforge = false

    private var keepDumps = true

    private var configs = emptyList<Path>()

    private val asked = mutableListOf<HttpRequestData>()

    private val engine = MockEngine { request ->
        asked += request
        val path = request.url.encodedPath
        when {
            path == "$base/" -> respond("""<a href="2026-10-01/">x</a> <a href="2026-11-01/">x</a>""")
            path.endsWith("/2026-11-01/xml/bzip2/SHA256SUMS") -> respond(sumsFor(path))
            path == "$base/2026-11-01/xml/bzip2/" -> respond(listing(file, body.size.toLong()))
            path == "/other/mediawiki_content_current/big/2026-11-01/xml/bzip2/" ->
                respond(listing("big-2026-11-01-p1p1.xml", 2_000_000_000L))
            path == "/other/mediawiki_content_current/unsized/2026-11-01/xml/bzip2/" ->
                respond("""<a href="unsized-2026-11-01-p1p1.xml">x</a>""")
            path == "/other/mediawiki_content_current/empty/2026-11-01/xml/bzip2/" ->
                respond(listing("empty-2026-11-01-p1p1.xml", 0))
            path.endsWith("/empty-2026-11-01-p1p1.xml") -> respond("")
            path == "/other/mediawiki_content_current/two/2026-11-01/xml/bzip2/" ->
                respond(
                    listing("two-2026-11-01-p1p1.xml", body.size.toLong()) +
                        "\n" +
                        listing("two-2026-11-01-p2p2.xml", body.size.toLong())
                )
            path == "/other/mediawiki_content_current/broken/2026-11-01/xml/bzip2/" ->
                respond(
                    listing("broken-2026-11-01-p1p1.xml", body.size.toLong()) +
                        "\n" +
                        listing("broken-2026-11-01-p2p2.xml", body.size.toLong())
                )
            path.endsWith("/") &&
                path.startsWith("/other/mediawiki_content_current/") &&
                path.count { it == '/' } == 4 ->
                if ("forbidden" in path) respond("", HttpStatusCode.Forbidden)
                else if ("none" in path) respond("") else respond("""<a href="2026-11-01/">x</a>""")
            path == "/w/" -> respond("""<a href="20261101/">x</a>""")
            path == "/w/20261101/dumpstatus.json" -> respond(status())
            path == "/w/20261101/$legacy" -> respond(body)
            path.endsWith("broken-2026-11-01-p2p2.xml") -> respond("", HttpStatusCode.Forbidden)
            path.endsWith(".xml") -> respond(body)
            else -> respond("", HttpStatusCode.NotFound)
        }
    }

    private fun listing(name: String, size: Long) =
        """<a href="$name">$name</a>   08-Nov-2026 09:22   $size"""

    private fun sumsFor(path: String): String {
        val wiki = path.removePrefix("/other/mediawiki_content_current/").substringBefore('/')
        val names =
            if (wiki == "broken" || wiki == "two")
                listOf("$wiki-2026-11-01-p1p1.xml", "$wiki-2026-11-01-p2p2.xml")
            else listOf("$wiki-2026-11-01-p1p1.xml")
        val content = if (wiki == "empty") ByteArray(0) else body
        return names.joinToString("") { "${SHA256().digest(content).toHexString()}  $it\n" }
    }

    private fun status(): String =
        """{"jobs": {"articlesdump": {"status": "done", "files": {"$legacy": """ +
            """{"size": ${body.size}, "url": "/elsewhere", "sha1": "${SHA1().digest(body).toHexString()}"}}}}}"""

    private suspend fun kwikibot(vararg argv: String, interactive: Boolean = false) =
        kwikibot(
                CliEnvironment(
                    searchPath = { configs },
                    engine = engine,
                    dumpCache = { if (keepDumps) DumpCache(root, shared) else null },
                    onToolforge = { toolforge },
                )
            )
            .test(argv.toList(), outputInteractive = interactive)

    private suspend fun get(vararg argv: String, interactive: Boolean = false) =
        kwikibot("dump", "get", *argv, "--contact", "https://example.org/me", interactive = interactive)

    @Test
    fun `a dump is downloaded once and found the second time without asking`() = runTest {
        val first = get("w")

        first.statusCode shouldBe 0
        first.stderr shouldContain "current dump of w on 2026-11-01: 1 files"
        first.stdout.trim() shouldBe
            Path(root, "other/mediawiki_content_current/w/2026-11-01/xml/bzip2").toString()
        SystemFileSystem.source(Path(first.stdout.trim(), file)).buffered().use {
            it.readByteArray()
        } shouldBe body
        asked.clear()

        val again = get("w")

        again.stderr shouldContain "already there"
        asked.map { it.url.encodedPath } shouldBe
            listOf("$base/", "$base/2026-11-01/xml/bzip2/SHA256SUMS", "$base/2026-11-01/xml/bzip2/")
    }

    @Test
    fun `a dry run says what would be downloaded and a contact is required`() = runTest {
        val dry = get("w", "--dry-run")
        val anonymous = kwikibot("dump", "get", "w")

        dry.stderr shouldContain "1 files"
        dry.stdout shouldBe ""
        asked.none { it.url.encodedPath.endsWith(file) } shouldBe true
        anonymous.statusCode shouldBe 1
        anonymous.stderr shouldContain "contact"
    }

    @Test
    fun `the contact can come from the configuration`() = runTest {
        val config = Path(root, "kwikibot.toml")
        SystemFileSystem.sink(config).buffered().use {
            it.write("[bot]\nname = \"B\"\ncontact = \"https://example.org\"\n".encodeToByteArray())
        }

        val result = kwikibot("dump", "get", "w", "--dry-run", "--config", config.toString())

        result.statusCode shouldBe 0
        asked.first().headers["User-Agent"].orEmpty() shouldContain "https://example.org"
    }

    @Test
    fun `a legacy dump is downloaded where the server keeps it`() = runTest {
        val result = get("w", "--set", "articles", "--date", "20261101")

        result.statusCode shouldBe 0
        result.stdout.trim() shouldBe Path(root, "w/20261101").toString()
        kwikibot("dump", "list").stdout shouldContain "w  articles  2026-11-01"
        kwikibot("dump", "verify", "w", "--set", "articles", "--date", "2026-11-01").stdout shouldContain
            "good"
        kwikibot("dump", "get", "w", "--set", "stubs").statusCode shouldBe 1
    }

    @Test
    fun `a release that is not finished or not there is refused`() = runTest {
        val unfinished = get("w", "--date", "2026-10-01")
        val none = kwikibot("dump", "dates", "none", "--contact", "https://example.org/me")
        val forbidden = kwikibot("dump", "dates", "forbidden", "--contact", "https://example.org/me")
        val misnamed = kwikibot("dump", "dates", "W!", "--contact", "https://example.org/me")

        unfinished.statusCode shouldBe 1
        unfinished.stderr shouldContain "no finished current dump of w on 2026-10-01"
        none.stderr shouldContain "Wikimedia has no current dump of none"
        forbidden.statusCode shouldBe 1
        misnamed.stderr shouldContain "database name"
    }

    @Test
    fun `nowhere to keep dumps is said`() = runTest {
        keepDumps = false

        kwikibot("dump", "list").stderr shouldContain "nowhere to keep dumps"
    }

    @Test
    fun `a download that fails says to run again and leaves a partial dump`() = runTest {
        val failed = get("broken")

        failed.statusCode shouldBe 1
        failed.stderr shouldContain "Run the same command again to resume."
        kwikibot("dump", "list").stdout shouldContain "partial, 1 files missing"
    }

    @Test
    fun `on Toolforge a large dump is refused unless allowed and a small one is fetched`() = runTest {
        toolforge = true

        val large = get("big")
        val unsized = get("unsized")

        large.statusCode shouldBe 1
        large.stderr shouldContain "over 1 GB"
        get("big", "--dry-run").statusCode shouldBe 0
        unsized.statusCode shouldBe 0
        get("w").statusCode shouldBe 0
    }

    @Test
    fun `progress is drawn on one line on a terminal`() = runTest {
        val sized = get("w", interactive = true)
        val unsized = get("unsized", interactive = true)

        sized.stderr shouldContain "\r1/1 files"
        sized.stderr shouldContain "100%"
        unsized.stderr shouldContain "\r1/1 files"
        unsized.stderr shouldNotContain "%"
    }

    @Test
    fun `the dates say which releases are finished`() = runTest {
        val result = kwikibot("dump", "dates", "w", "--contact", "https://example.org/me")

        result.stdout shouldContain "2026-11-01  finished, ${sizeOf(body.size.toLong())} in 1 files"
        result.stdout shouldContain "2026-10-01  not finished"
    }

    @Test
    fun `the cache is listed and checked and a corrupt file fails the check`() = runTest {
        kwikibot("dump", "verify").stderr shouldContain "no dumps to check"
        kwikibot("dump", "list").stdout shouldContain "no dumps"
        get("w")

        kwikibot("dump", "list").stdout shouldContain "w  current  2026-11-01"
        kwikibot("dump", "verify").stdout shouldContain "good"
        kwikibot("dump", "verify", "w", "--set", "articles").stderr shouldContain "no dumps to check"
        kwikibot("dump", "verify", "--set", "stubs").statusCode shouldBe 1
        kwikibot("dump", "verify", "--date", "2026-10-01").stderr shouldContain "no dumps to check"
        val path = Path(root, "other/mediawiki_content_current/w/2026-11-01/xml/bzip2/$file")
        SystemFileSystem.sink(path).buffered().use {
            it.write(body.copyOf().also { bytes -> bytes[0] = 'X'.code.toByte() })
        }
        val bad = kwikibot("dump", "verify", "w")

        bad.statusCode shouldBe 1
        bad.stdout shouldContain "bad: $file, removed"
    }

    @Test
    fun `a dump in a read-only directory is used and checked where it is`() = runTest {
        val public = temporaryDirectory("kwikibot-dump-public")
        val directory = Path(public, "other/mediawiki_content_current/w/2026-11-01/xml/bzip2")
        SystemFileSystem.createDirectories(directory)
        write(Path(directory, file), body)
        write(
            Path(directory, "SHA256SUMS"),
            "${SHA256().digest(body).toHexString()}  $file\n".encodeToByteArray(),
        )
        shared = listOf(public)

        val found = get("w")
        write(Path(directory, file), body.copyOf().also { it[0] = 'X'.code.toByte() })
        val bad = kwikibot("dump", "verify", "w")

        found.stderr shouldContain "already there"
        found.stdout.trim() shouldBe directory.toString()
        asked.none { it.url.encodedPath.endsWith(file) } shouldBe true
        bad.stdout shouldContain "bad: $file"
        bad.stdout shouldNotContain "removed"
    }

    @Test
    fun `a dump is pruned and removed and the connections stay within Wikimedia's limit`() = runTest {
        kwikibot("dump", "prune").stdout shouldContain "nothing to remove"
        get("w")

        kwikibot("dump", "prune", "--keep", "0", "--dry-run").stdout shouldContain
            "would remove w  current  2026-11-01"
        kwikibot("dump", "prune", "--max-size", "1K").stdout shouldContain "nothing to remove"
        kwikibot("dump", "rm", "w", "2026-11-01").stdout shouldContain "removed w"
        kwikibot("dump", "rm", "w", "2026-11-01").stderr shouldContain "the cache has no current dump"
        kwikibot("dump", "list").stdout shouldContain "no dumps"
        get("w", "--connections", "4").statusCode shouldBe 1
        get("w")
        kwikibot("dump", "prune", "--keep", "0", "--max-size", "0").stdout shouldContain "removed w"
    }

    @Test
    fun `a dump another process is fetching is not removed`() = runTest {
        get("w")
        val directory = Path(root, "other/mediawiki_content_current/w/2026-11-01/xml/bzip2")
        write(
            Path(directory, ".current.lock"),
            """{"token": "other", "heartbeat": "${Clock.System.now()}"}""".encodeToByteArray(),
        )

        val refused = kwikibot("dump", "rm", "w", "20261101")

        refused.statusCode shouldBe 1
        refused.stderr shouldContain "another process"
    }

    @Test
    fun `the dump commands say where dumps are kept`() = runTest {
        kwikibot("dump", "--help").stdout shouldContain "Dumps are kept in \$${DumpCache.CACHE_VARIABLE}"
    }

    @Test
    fun `the contact can come from a configuration on the search path`() = runTest {
        val config = Path(root, "found.toml")
        write(config, "[bot]\nname = \"B\"\ncontact = \"https://example.org/found\"\n".encodeToByteArray())
        configs = listOf(config)

        kwikibot("dump", "get", "w", "--dry-run").statusCode shouldBe 0
        asked.first().headers["User-Agent"].orEmpty() shouldContain "https://example.org/found"
    }

    @Test
    fun `a wiki with no finished release at all is refused without a date`() = runTest {
        val result = get("none")

        result.statusCode shouldBe 1
        result.stderr shouldContain "Wikimedia has no finished current dump of none\n"
    }

    @Test
    fun `on Toolforge a large dump is fetched when allowed`() = runTest {
        toolforge = true

        get("big", "--allow-large").stderr shouldNotContain "over 1 GB"
    }

    @Test
    fun `a release of empty files is drawn on a terminal without a share`() = runTest {
        val result = get("empty", interactive = true)

        result.statusCode shouldBe 0
        result.stderr shouldContain "\r1/1 files, 0 bytes"
        result.stderr shouldNotContain "%"
    }

    @Test
    fun `away from a terminal each file finished is one line however often the downloads report`() = runTest {
        val result = get("two", "--connections", "2")

        result.statusCode shouldBe 0
        result.stderr
            .lines()
            .filter { "/2 files" in it }
            .map { it.substringBefore(" files") } shouldContainExactlyInAnyOrder listOf("0/2", "1/2", "2/2")
    }

    @Test
    fun `a dump another process is fetching is not fetched again`() = runTest {
        val directory = Path(root, "other/mediawiki_content_current/w/2026-11-01/xml/bzip2")
        SystemFileSystem.createDirectories(directory)
        write(
            Path(directory, ".current.lock"),
            """{"token": "other", "heartbeat": "${Clock.System.now()}"}""".encodeToByteArray(),
        )

        val refused = get("w")

        refused.statusCode shouldBe 1
        refused.stderr shouldContain "another process"
        refused.stderr shouldContain "Run the same command again to resume."
    }

    @Test
    fun `only the dumps of the wiki set and date named are checked or removed`() = runTest {
        get("w")
        get("unsized")
        get("w", "--set", "articles", "--date", "20261101")

        kwikibot("dump", "verify", "w", "--set", "current").stdout shouldBe "w  current  2026-11-01  good\n"
        kwikibot("dump", "rm", "w", "2026-10-01").stderr shouldContain
            "the cache has no current dump of w on 2026-10-01"
        kwikibot("dump", "rm", "w", "2026-11-01", "--set", "articles").stdout shouldContain
            "removed w  articles  2026-11-01"
        kwikibot("dump", "list").stdout shouldNotContain "articles"
    }

    @Test
    fun `sizes and dates are read and written as people write them`() {
        bytesOf("50G") shouldBe 50_000_000_000L
        bytesOf("1.5M") shouldBe 1_500_000L
        bytesOf("2T") shouldBe 2_000_000_000_000L
        bytesOf("123") shouldBe 123L
        assertFailsWith<IllegalArgumentException> { bytesOf("lots") }
        assertFailsWith<IllegalArgumentException> { bytesOf("-1K") }
        assertFailsWith<IllegalArgumentException> { bytesOf("") }.message shouldBe
            "expected a size such as 50G, not ''"
        sizeOf(2_023_233_975L) shouldBe "2.0 GB"
        sizeOf(242_325L) shouldBe "242.3 KB"
        sizeOf(999L) shouldBe "999 bytes"
        sizeOf(null) shouldBe "unknown size"
        dateOf("20261101") shouldBe LocalDate(2026, 11, 1)
        dateOf("2026-11-01") shouldBe LocalDate(2026, 11, 1)
        assertFailsWith<IllegalArgumentException> { dateOf("20261340") }
        assertFailsWith<IllegalArgumentException> { dateOf("soon") }
    }

    private fun write(path: Path, bytes: ByteArray) {
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
    }
}

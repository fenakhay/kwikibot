package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.IOException

class WikimediaDumpsTest {

    private val userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot")

    private val asked = mutableListOf<HttpRequestData>()

    private val sum = "b".repeat(64)

    private companion object {
        const val FILE = "iuwiktionary-2026-10-01-p17p3365.xml.bz2"
    }

    @Test
    fun `the newest finished export is found passing over one that is not published yet`() = runTest {
        val dumps = dumps { request ->
            when (request.url.encodedPath) {
                "/other/mediawiki_content_current/iuwiktionary/" ->
                    text("""<a href="2026-10-01/">x</a> <a href="2026-11-01/">x</a>""")
                "/other/mediawiki_content_current/iuwiktionary/2026-10-01/xml/bzip2/SHA256SUMS" ->
                    text("$sum  iuwiktionary-2026-10-01-p17p3365.xml.bz2\n")
                "/other/mediawiki_content_current/iuwiktionary/2026-10-01/xml/bzip2/" ->
                    text("""<a href="$FILE">i</a>   08-Oct-2026 02:05   242325""")
                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val release = dumps.latest("iuwiktionary").shouldNotBeNull()

        release.date shouldBe LocalDate(2026, 10, 1)
        release.files.single() shouldBe
            DumpFile("iuwiktionary-2026-10-01-p17p3365.xml.bz2", 242_325L, sha256 = sum)
        release.size shouldBe 242_325L
        asked.all { it.headers[HttpHeaders.UserAgent].orEmpty().contains("TestBot") } shouldBe true
        dumps.urlOf(release, release.files.single()) shouldBe
            "https://dumps.wikimedia.org/other/mediawiki_content_current/iuwiktionary/2026-10-01/xml/bzip2/" +
                "iuwiktionary-2026-10-01-p17p3365.xml.bz2"
    }

    @Test
    fun `a legacy release is read from dumpstatus json and a wiki with nothing is no dates`() = runTest {
        val dumps = dumps { request ->
            when (request.url.encodedPath) {
                "/iuwiktionary/20261101/dumpstatus.json" ->
                    text(
                        """{"jobs": {"articlesdump": {"status": "done", "files": {
                           "iuwiktionary-20261101-pages-articles.xml.bz2": {"size": 136119, "sha1": "${"c".repeat(40)}"}}}}}"""
                    )
                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val release =
            dumps.release("iuwiktionary", LocalDate(2026, 11, 1), DumpSet.Legacy.ARTICLES).shouldNotBeNull()

        release.files.single().sha1 shouldBe "c".repeat(40)
        dumps.dates("nowiki", DumpSet.Legacy.ARTICLES) shouldBe emptyList()
        dumps.release("iuwiktionary", LocalDate(2026, 11, 1), DumpSet.Legacy.MULTISTREAM).shouldBeNull()
    }

    @Test
    fun `a busy server is asked again after the wait it names`() = runTest {
        var tries = 0
        val dumps =
            dumps(RetryPolicy(maxRetries = 2)) {
                if (tries++ == 0)
                    respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "30"))
                else text("""<a href="2026-11-01/">x</a>""")
            }

        dumps.dates("iuwiktionary") shouldBe listOf(LocalDate(2026, 11, 1))
        currentTime shouldBe 30.seconds.inWholeMilliseconds
    }

    @Test
    fun `a refusal is raised at once and a mirror only changes where files come from`() = runTest {
        val dumps =
            dumps(RetryPolicy(maxRetries = 3), mirror = "https://dumps.wikimedia.your.org/") {
                respond("go away", HttpStatusCode.Forbidden)
            }

        shouldThrow<WikiError.Transport.Refused> { dumps.dates("iuwiktionary") }
        asked.size shouldBe 1
        asked.single().url.host shouldBe "dumps.wikimedia.org"
        val release =
            DumpRelease("w", DumpSet.Export.CURRENT, LocalDate(2026, 11, 1), listOf(DumpFile("f.xml.bz2", 1)))
        dumps.urlOf(release, release.files.single()) shouldContain "dumps.wikimedia.your.org/other/"
        dumps.urlOf(release, release.files.single(), primary = true) shouldContain
            "dumps.wikimedia.org/other/"
    }

    @Test
    fun `more connections than Wikimedia allows and a wiki id that is not one are refused before asking`() =
        runTest {
            assertFailsWith<IllegalArgumentException> { dumps(connections = 4) { text("") } }
            assertFailsWith<IllegalArgumentException> { dumps { text("") }.dates("../etc") }
            asked.size shouldBe 0
        }

    @Test
    fun `an export whose listing is refused has no sizes and a broken status file is no release`() = runTest {
        val dumps = dumps { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("SHA256SUMS") -> text("$sum  $FILE\n")
                path.endsWith("dumpstatus.json") -> text("{not json")
                else -> respond("", HttpStatusCode.Forbidden)
            }
        }

        val release = dumps.release("iuwiktionary", LocalDate(2026, 10, 1)).shouldNotBeNull()

        release.files.single().size.shouldBeNull()
        release.size.shouldBeNull()
        dumps.release("iuwiktionary", LocalDate(2026, 10, 1), DumpSet.Legacy.ARTICLES).shouldBeNull()
    }

    @Test
    fun `a failing server and a dropped connection are asked again until the tries run out`() = runTest {
        var tries = 0
        val dumps =
            dumps(RetryPolicy(maxRetries = 2)) {
                when (tries++) {
                    0 -> respond("", HttpStatusCode.ServiceUnavailable)
                    1 -> throw IOException("reset")
                    else -> text("""<a href="2026-11-01/">x</a>""")
                }
            }
        val failing = dumps(RetryPolicy(maxRetries = 1)) { respond("", HttpStatusCode.InternalServerError) }

        dumps.dates("iuwiktionary") shouldBe listOf(LocalDate(2026, 11, 1))
        shouldThrow<WikiError.Transport> { failing.dates("iuwiktionary") }
        tries shouldBe 3
    }

    @Test
    fun `a release whose sums name no file is no release`() = runTest {
        val dumps = dumps { request ->
            if (request.url.encodedPath.endsWith("SHA256SUMS")) text("")
            else respond("", HttpStatusCode.NotFound)
        }

        dumps.release("iuwiktionary", LocalDate(2026, 10, 1)).shouldBeNull()
        dumps.release("iuwiktionary", LocalDate(2026, 10, 1), DumpSet.Legacy.ARTICLES).shouldBeNull()
    }

    @Test
    fun `an answer that is neither a success nor a failure is refused with its status`() = runTest {
        val dumps = dumps { respond("", HttpStatusCode.NotModified) }

        val refused = shouldThrow<WikiError.Transport.Refused> { dumps.dates("iuwiktionary") }

        refused.status shouldBe 304
        refused.detail shouldBe "the dump server answered 304"
    }

    @Test
    fun `a failure that is not the connection's is passed on as it is`() = runTest {
        val dumps = dumps(RetryPolicy(maxRetries = 3)) { throw IllegalArgumentException("the engine broke") }

        shouldThrow<IllegalArgumentException> { dumps.dates("iuwiktionary") }.message shouldBe
            "the engine broke"
        asked.size shouldBe 1
    }

    @Test
    fun `fewer than one connection is refused`() {
        assertFailsWith<IllegalArgumentException> { dumps(connections = 0) { text("") } }
    }

    private fun dumps(
        retry: RetryPolicy = RetryPolicy.NONE,
        mirror: String? = null,
        connections: Int = WikimediaDumps.DEFAULT_CONNECTIONS,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): WikimediaDumps {
        val engine = MockEngine { request ->
            asked += request
            handler(request)
        }
        return WikimediaDumps(
            HttpClient(engine),
            userAgent,
            retry,
            mirror = mirror,
            connections = connections,
        )
    }

    private fun MockRequestHandleScope.text(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html"))
}

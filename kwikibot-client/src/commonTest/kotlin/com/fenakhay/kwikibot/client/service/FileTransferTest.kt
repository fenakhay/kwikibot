package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.ApiFileService
import com.fenakhay.kwikibot.client.internal.quotedFileName
import com.fenakhay.kwikibot.client.temporaryDirectory
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.file.UploadOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import com.fenakhay.kwikibot.testkit.MockTransport
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.FileNotFoundException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.serialization.json.JsonPrimitive

/**
 * Moving a file's bytes to and from a wiki over HTTP: where a download lands, what it is held to, and what an
 * upload does when the wiki or the connection answers out of turn.
 */
class FileTransferTest {

    private val wiki = WikiId("commonswiki")
    private val file = PageRef(wiki, Title.Local(Namespace.FILE, "Volcano.jpg"))
    private val userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot")

    @Test
    fun `a file service with nothing to carry a file says so when asked to move one`() = runTest {
        val message =
            "this wiki was built on a transport alone, which cannot carry a file; build it with an " +
                "HttpClient and a UserAgent to upload or download"
        val bare = service(http = null)
        val nameless = service(http = HttpClient(MockEngine { respondJson("{}") }), agent = null)
        val directory = temporaryDirectory("kwikibot-transfer")

        for (service in listOf(bare, nameless)) {
            assertFailsWith<IllegalStateException> { service.download(file, directory) }.message shouldBe
                message
            assertFailsWith<IllegalStateException> { service.upload(tempFile(ByteArray(4)), file) }
                .message shouldBe message
        }
        SystemFileSystem.list(directory) shouldBe emptyList()
    }

    @Test
    fun `a download to a file that is already there takes its place`() = runTest {
        val target = Path(temporaryDirectory("kwikibot-transfer"), "kept.jpg")
        target.write("old")

        serving("data").download(file, target) shouldBe target

        target.read() shouldBe "data"
    }

    @Test
    fun `a download to a bare file name lands beside wherever the program runs`() = runTest {
        val target = Path("kwikibot-transfer-${Uuid.random()}.jpg")

        try {
            serving("data").download(file, target) shouldBe target

            target.read() shouldBe "data"
            SystemFileSystem.exists(Path(".${target.name}.part")) shouldBe false
        } finally {
            SystemFileSystem.delete(target, mustExist = false)
        }
    }

    @Test
    fun `a file linked over HTTP is fetched over HTTPS only when the wiki is`() = runTest {
        val fetched = mutableListOf<String>()
        fun wikiServedOver(secure: Boolean) =
            service(secure = secure) { request ->
                if (request.url.host == "upload.example.org") {
                    fetched += request.url.protocol.name
                    respond("data", HttpStatusCode.OK)
                } else {
                    respondJson(info(""""url":"HTTP://upload.example.org/x","size":4"""))
                }
            }
        val directory = temporaryDirectory("kwikibot-transfer")

        wikiServedOver(secure = true).download(file, directory)
        wikiServedOver(secure = false).download(file, directory)

        fetched shouldBe listOf("https", "http")
    }

    @Test
    fun `an answer that neither succeeds nor fails is refused and puts no file in place`() = runTest {
        val service = service { request ->
            if (request.url.host == "upload.example.org") {
                respond("data", HttpStatusCode.MultipleChoices)
            } else {
                respondJson(info(""""url":"https://upload.example.org/x","size":4"""))
            }
        }
        val directory = temporaryDirectory("kwikibot-transfer")

        val refusal = assertFailsWith<WikiError.Transport.Refused> { service.download(file, directory) }

        refusal.status shouldBe HttpStatusCode.MultipleChoices.value
        SystemFileSystem.list(directory) shouldBe emptyList()
    }

    @Test
    fun `a file whose size and hash the wiki does not report is taken as it comes`() = runTest {
        val directory = temporaryDirectory("kwikibot-transfer")

        val target =
            serving("any number of bytes", """"url":"https://upload.example.org/x"""")
                .download(file, directory)

        target.read() shouldBe "any number of bytes"
    }

    @Test
    fun `a control character in a title becomes an underscore in the file's name`() = runTest {
        val directory = temporaryDirectory("kwikibot-transfer")
        val odd = PageRef(wiki, Title.Local(Namespace.FILE, "Vol\u0007ca\nno.jpg"))

        serving("data").download(odd, directory).name shouldBe "Vol_ca_no.jpg"
    }

    @Test
    fun `a title of blanks or of dots names no file to download to`() = runTest {
        val directory = temporaryDirectory("kwikibot-transfer")

        for (text in listOf(" ", "...")) {
            assertFailsWith<IllegalArgumentException> {
                    serving("data").download(PageRef(wiki, Title.Local(Namespace.FILE, text)), directory)
                }
                .message shouldBe "no safe file name for $text"
        }
    }

    @Test
    fun `uploading a file that is not there fails before the wiki is asked`() = runTest {
        var asked = 0
        val service = service {
            asked++
            respondJson("{}")
        }
        val missing = Path(temporaryDirectory("kwikibot-transfer"), "missing.jpg")

        assertFailsWith<FileNotFoundException> { service.upload(missing, file) }.message shouldBe
            "no file at $missing"
        asked shouldBe 0
    }

    @Test
    fun `an upload cancelled while a chunk is on its way stops as cancelled`() = runTest {
        val service = service { request -> tokenOr(request) { throw CancellationException("stopped") } }

        assertFailsWith<CancellationException> {
            service.upload(tempFile(ByteArray(CHUNK * 2)), file, chunkSize = CHUNK)
        }
    }

    @Test
    fun `a chunk the wiki says it holds counts wherever the answer puts the offset it expects`() = runTest {
        val offsets = mutableListOf<String?>()
        val service = service { request ->
            tokenOr(request) {
                val offset = request.fields()["offset"]
                offsets += offset
                when (offset) {
                    "8" ->
                        respondJson("""{"errors":[{"code":"stashfailed","text":"Bad offset","offset":16}]}""")
                    null -> respondJson(SUCCESS)
                    else -> respondJson(STASHED)
                }
            }
        }

        service
            .upload(tempFile(ByteArray(CHUNK * 3)), file, chunkSize = CHUNK)
            .shouldBeInstanceOf<UploadOutcome.Uploaded>()

        offsets shouldBe listOf("0", "8", "16", null)
    }

    @Test
    fun `a chunk refused for another reason or without the offset expected ends the upload`() = runTest {
        val refusals =
            listOf(
                """{"errors":[{"code":"stashfailed","text":"Bad offset","data":{}}]}""",
                """{"errors":[{"code":"verification-error","text":"Not an image."}]}""",
            )

        val codes = refusals.map { refusal ->
            val service = service { request ->
                tokenOr(request) {
                    if (request.fields()["offset"] == "8") respondJson(refusal) else respondJson(STASHED)
                }
            }
            assertFailsWith<WikiError.Api> {
                    service.upload(tempFile(ByteArray(CHUNK * 3)), file, chunkSize = CHUNK)
                }
                .code
        }

        codes shouldBe listOf("stashfailed", "verification-error")
    }

    @Test
    fun `a later chunk that cannot be sent ends the upload with the failure`() = runTest {
        val service = service { request ->
            tokenOr(request) {
                if (request.fields()["offset"] == "8") throw IOException("connection reset")
                respondJson(STASHED)
            }
        }

        assertFailsWith<IOException> {
                service.upload(tempFile(ByteArray(CHUNK * 2)), file, chunkSize = CHUNK)
            }
            .message shouldBe "connection reset"
    }

    @Test
    fun `a wiki that says how long to wait is asked again no sooner`() = runTest {
        var asked = 0
        val service =
            service(retry = RetryPolicy(maxRetries = 2, initialDelay = 1.seconds)) { request ->
                tokenOr(request) {
                    asked++
                    when (asked) {
                        1 -> respondWaiting(retryAfter = "30")
                        2 -> respondWaiting(retryAfter = "soon")
                        else -> respondJson(SUCCESS)
                    }
                }
            }

        service.upload(tempFile(ByteArray(4)), file).shouldBeInstanceOf<UploadOutcome.Uploaded>()

        asked shouldBe 3
        currentTime shouldBe 32_000
    }

    @Test
    fun `a wiki still saying wait when the retries are spent is the refusal it gave`() = runTest {
        val sent = mutableListOf<String?>()
        val service =
            service(maxlag = 5) { request ->
                tokenOr(request) {
                    sent += request.fields()["maxlag"]
                    respondWaiting(retryAfter = null)
                }
            }

        service.upload(tempFile(ByteArray(4)), file) shouldBe UploadOutcome.Refused("maxlag", "lagged")

        sent shouldBe listOf("5")
    }

    @Test
    fun `a chunk lost to a failure that says nothing is sent again`() = runTest {
        var asked = 0
        val service =
            service(retry = RetryPolicy(maxRetries = 1, initialDelay = 1.seconds)) { request ->
                tokenOr(request) {
                    asked++
                    when {
                        asked == 1 -> throw IOException()
                        request.fields()["offset"] == null -> respondJson(SUCCESS)
                        else -> respondJson(STASHED)
                    }
                }
            }

        service
            .upload(tempFile(ByteArray(CHUNK * 2)), file, chunkSize = CHUNK)
            .shouldBeInstanceOf<UploadOutcome.Uploaded>()

        asked shouldBe 4
    }

    @Test
    fun `a control character in an uploaded file's name becomes an underscore in its header`() {
        quotedFileName("Vol\rca\nno\u0000.jpg") shouldBe "\"Vol_ca_no_.jpg\""
        quotedFileName("a\\b\"c") shouldBe "\"a\\\\b\\\"c\""
    }

    /** A wiki that reports [described] of the file and hands [body] over for it. */
    private fun TestScope.serving(
        body: String,
        described: String = """"url":"https://upload.example.org/x","size":${body.length}""",
    ): FileService = service { request ->
        if (request.url.host == "upload.example.org") {
            respond(body, HttpStatusCode.OK)
        } else {
            respondJson(info(described, request.url.parameters["titles"].orEmpty()))
        }
    }

    private fun info(described: String, title: String = "File:Volcano.jpg"): String =
        """{"query":{"pages":[{"ns":6,"title":${JsonPrimitive(title)},"imageinfo":[{$described}]}]}}"""

    private fun tempFile(bytes: ByteArray): Path {
        val path = Path(temporaryDirectory("kwikibot-transfer"), "Volcano.jpg")
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
        return path
    }

    private fun Path.write(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.write(text.encodeToByteArray()) }
    }

    private fun Path.read(): String = SystemFileSystem.source(this).buffered().use { it.readString() }

    private suspend fun HttpRequestData.fields(): Map<String, String> =
        Regex("""name="?(\w+)"?\r\n(?:[^\r\n]+\r\n)*\r\n([^\r]*)\r\n""")
            .findAll(body.toByteArray().decodeToString())
            .associate { it.groupValues[1] to it.groupValues[2] }

    private fun TestScope.service(
        secure: Boolean = true,
        retry: RetryPolicy = RetryPolicy.NONE,
        maxlag: Int? = null,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): FileService =
        service(http = HttpClient(MockEngine(handler)), secure = secure, retry = retry, maxlag = maxlag)

    /**
     * A file service moving files over [http], whose own questions a transport answers through the same
     * client when there is one, and with a file nobody could fetch when there is none.
     */
    private fun TestScope.service(
        http: HttpClient?,
        agent: UserAgent? = userAgent,
        secure: Boolean = true,
        retry: RetryPolicy = RetryPolicy.NONE,
        maxlag: Int? = null,
    ): FileService {
        val endpoint = ApiEndpoint("commons.wikimedia.org", secure = secure)
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val transport =
            if (http == null || agent == null) {
                MockTransport(endpoint) { request ->
                    if (request.params["meta"] == "tokens") {
                        MockTransport.json("""{"query":{"tokens":{"csrftoken":"T"}}}""")
                    } else {
                        MockTransport.json(info(""""url":"https://upload.example.org/x","size":4"""))
                    }
                }
            } else {
                KtorTransport(
                    client = http,
                    endpoint = endpoint,
                    userAgent = agent,
                    throttle = throttle,
                    retry = RetryPolicy.NONE,
                )
            }

        return ApiFileService(
            transport = transport,
            tokens = TokenStore(transport),
            decoder = PageDecoder(wiki, NamespaceMap.CANONICAL),
            namespaces = NamespaceMap.CANONICAL,
            http = http,
            endpoint = endpoint,
            userAgent = agent,
            throttle = throttle,
            retry = retry,
            maxlag = maxlag,
        )
    }

    private suspend fun MockRequestHandleScope.tokenOr(
        request: HttpRequestData,
        answer: suspend MockRequestHandleScope.() -> HttpResponseData,
    ): HttpResponseData =
        if (request.url.parameters["meta"] == "tokens") {
            respondJson("""{"query":{"tokens":{"csrftoken":"T"}}}""")
        } else {
            answer()
        }

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    /** The wiki saying its replicas lag, with or without how long to stay away. */
    private fun MockRequestHandleScope.respondWaiting(retryAfter: String?): HttpResponseData =
        respond(
            """{"error":{"code":"maxlag","info":"lagged"}}""",
            HttpStatusCode.OK,
            if (retryAfter == null) headersOf() else headersOf(HttpHeaders.RetryAfter, retryAfter),
        )

    private companion object {
        const val CHUNK = 8
        const val STASHED = """{"upload":{"result":"Continue","filekey":"KEY"}}"""
        const val SUCCESS = """{"upload":{"result":"Success"}}"""
    }
}

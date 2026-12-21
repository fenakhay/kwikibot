package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.temporaryDirectory
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlin.random.Random
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlinx.serialization.json.JsonPrimitive
import org.kotlincrypto.hash.sha1.SHA1
import org.kotlincrypto.hash.sha2.SHA256

class ResumableDownloadTest {

    private val content = Random(7).nextBytes(10_000)

    private val name = "w-2026-11-01-p1p9.xml.bz2"

    private val asked = mutableListOf<HttpRequestData>()

    @Test
    fun `a file arrives whole and is checked and leaves nothing beside it`() = runTest {
        val directory = temporaryDirectory("download")

        val path = download(directory) { serve(it) }.run()

        readBytes(path) shouldBe content
        SystemFileSystem.list(directory).map { it.name } shouldBe listOf(name)
        asked.single().headers[HttpHeaders.UserAgent].orEmpty() shouldContain "TestBot"
        asked.single().headers[HttpHeaders.AcceptEncoding] shouldBe "identity"
    }

    @Test
    fun `what an earlier try left is kept and only the rest is asked for`() = runTest {
        val directory = temporaryDirectory("download")
        leftOver(directory, 4_000, etag = "\"v1\"")

        val path = download(directory) { serve(it) }.run()

        readBytes(path) shouldBe content
        asked.single().headers[HttpHeaders.Range] shouldBe "bytes=4000-"
        asked.single().headers[HttpHeaders.IfRange] shouldBe "\"v1\""
    }

    @Test
    fun `a server that sends the whole file to a range request starts the part over`() = runTest {
        val directory = temporaryDirectory("download")
        leftOver(directory, 4_000, etag = "\"old\"")

        val path = download(directory) { serve(it, ranges = false) }.run()

        readBytes(path) shouldBe content
    }

    @Test
    fun `connections that drop again and again still finish while each one brings something`() = runTest {
        val directory = temporaryDirectory("download")

        val path = download(directory, RetryPolicy(maxRetries = 1)) { serve(it, upTo = 3_000) }.run()

        readBytes(path) shouldBe content
        asked.size shouldBe 4
    }

    @Test
    fun `a file that does not hash to its sum is refused after one more try when it was resumed`() = runTest {
        val wrong = content.copyOf().also { it[9_999] = (it[9_999] + 1).toByte() }
        val fresh = temporaryDirectory("download")
        val resumedFrom = temporaryDirectory("download")
        leftOver(resumedFrom, 2_000, etag = "\"v1\"")

        shouldThrow<WikiError.Transport.Refused> { download(fresh) { serve(it, bytes = wrong) }.run() }
            .message
            .orEmpty() shouldContain "does not hash"
        asked.size shouldBe 1
        asked.clear()
        shouldThrow<WikiError.Transport.Refused> {
            download(resumedFrom) { serve(it, bytes = wrong) }.run()
        }
        asked.map { it.headers[HttpHeaders.Range] } shouldBe listOf("bytes=2000-", null)
        SystemFileSystem.list(resumedFrom).shouldBeEmptyOfParts()
    }

    @Test
    fun `a body longer than the release says is refused`() = runTest {
        val directory = temporaryDirectory("download")

        shouldThrow<WikiError.Transport.Refused> {
                download(directory) { serve(it, bytes = content + 1) }.run()
            }
            .message
            .orEmpty() shouldContain "longer than"
    }

    @Test
    fun `a file the mirror does not have yet comes from the dump server`() = runTest {
        val directory = temporaryDirectory("download")

        val path =
            download(directory, mirror = "https://mirror.example") {
                    if (it.url.host == "mirror.example") respond("", HttpStatusCode.NotFound) else serve(it)
                }
                .run()

        readBytes(path) shouldBe content
        asked.map { it.url.host } shouldBe listOf("mirror.example", "dumps.wikimedia.org")
    }

    @Test
    fun `a part already whole is checked without being sent again`() = runTest {
        val directory = temporaryDirectory("download")
        leftOver(directory, content.size, etag = "\"v1\"")

        val path =
            download(directory) {
                    respond(
                        "",
                        HttpStatusCode.RequestedRangeNotSatisfiable,
                        headersOf(HttpHeaders.ContentRange, "bytes */${content.size}"),
                    )
                }
                .run()

        readBytes(path) shouldBe content
    }

    @Test
    fun `a connection that goes quiet is given up on and tried again`() = runTest {
        val directory = temporaryDirectory("download")
        var first = true

        val path =
            download(directory, RetryPolicy(maxRetries = 1)) {
                    if (first) {
                        first = false
                        respond(ByteChannel(), HttpStatusCode.OK)
                    } else {
                        serve(it)
                    }
                }
                .run()

        readBytes(path) shouldBe content
    }

    @Test
    fun `a legacy file is checked by its SHA-1`() = runTest {
        val directory = temporaryDirectory("download")
        val sha1 = SHA1().digest(content).toHexString()

        val path =
            download(directory, file = DumpFile(name, content.size.toLong(), sha1 = sha1)) { serve(it) }.run()

        readBytes(path) shouldBe content
    }

    @Test
    fun `a note that cannot be read or names another sum or a part too long starts the file over`() =
        runTest {
            val notes =
                listOf(
                    "not json",
                    """{"url": "x", "checksum": "sha256:${"0".repeat(64)}"}""",
                    """{"url": "x", "checksum": "sha256:${SHA256().digest(content).toHexString()}"}""",
                    """{"url": "x", "checksum": {"sha256": "${SHA256().digest(content).toHexString()}"}}""",
                )
            for ([index, note] in notes.withIndex()) {
                val directory = temporaryDirectory("download")
                val length = if (index == 2) content.size + 10 else 4_000
                SystemFileSystem.sink(Path(directory, ".$name.part")).buffered().use {
                    it.write(content + ByteArray(10), 0, length)
                }
                writeWhole(Path(directory, ".$name.part.json"), note)
                asked.clear()

                readBytes(download(directory) { serve(it) }.run()) shouldBe content
                asked.single().headers[HttpHeaders.Range] shouldBe null
            }
        }

    @Test
    fun `a range that starts elsewhere or answers no size starts the part over`() = runTest {
        val directory = temporaryDirectory("download")
        leftOver(directory, 4_000, etag = "\"v1\"")
        val answers =
            ArrayDeque(
                listOf<MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>(
                    {
                        respond(
                            ByteArray(0),
                            HttpStatusCode.PartialContent,
                            headersOf(HttpHeaders.ContentRange, "items"),
                        )
                    },
                    { respond("", HttpStatusCode.RequestedRangeNotSatisfiable) },
                    { serve(it) },
                )
            )

        val path = download(directory) { answers.removeFirst()(this, it) }.run()

        readBytes(path) shouldBe content
        asked.map { it.headers[HttpHeaders.Range] } shouldBe listOf("bytes=4000-", null, null)
    }

    @Test
    fun `a server that keeps sending what was not asked for is refused`() = runTest {
        val directory = temporaryDirectory("download")

        val failure =
            shouldThrow<WikiError.Transport.Refused> {
                download(directory) {
                        respond(
                            content,
                            HttpStatusCode.PartialContent,
                            headersOf(HttpHeaders.ContentRange, "bytes 5-9/10"),
                        )
                    }
                    .run()
            }

        failure.message.orEmpty() shouldContain "not asked for"
    }

    @Test
    fun `a file the dump server itself refuses or does not have is not asked for again`() = runTest {
        for (status in listOf(HttpStatusCode.NotFound, HttpStatusCode.Forbidden)) {
            asked.clear()

            shouldThrow<WikiError> {
                download(temporaryDirectory("download"), RetryPolicy(maxRetries = 3)) { respond("", status) }
                    .run()
            }

            asked.size shouldBe 1
        }
    }

    @Test
    fun `a file whose size is not known is taken as it comes and a rate limit is waited out`() = runTest {
        val directory = temporaryDirectory("download")
        var limited = true
        val unsized = DumpFile(name, null, sha256 = SHA256().digest(content).toHexString())

        val path =
            download(directory, RetryPolicy(maxRetries = 1), file = unsized) {
                    if (limited) {
                        limited = false
                        respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1"))
                    } else {
                        respond(content, HttpStatusCode.OK)
                    }
                }
                .run()

        readBytes(path) shouldBe content
        asked.size shouldBe 2
    }

    @Test
    fun `a note that names no sum or a part left empty starts from the beginning`() = runTest {
        val sum = SHA256().digest(content).toHexString()
        for (note in listOf("""{"url": "x"}""", """{"url": "x", "checksum": "sha256:$sum"}""")) {
            val directory = temporaryDirectory("download")
            SystemFileSystem.sink(Path(directory, ".$name.part")).buffered().use { it.write(ByteArray(0)) }
            writeWhole(Path(directory, ".$name.part.json"), note)
            asked.clear()

            readBytes(download(directory) { serve(it) }.run()) shouldBe content

            asked.single().headers[HttpHeaders.Range] shouldBe null
        }
    }

    @Test
    fun `a part of a file whose size is not known is resumed without naming a version it was`() = runTest {
        val directory = temporaryDirectory("download")
        val sum = SHA256().digest(content).toHexString()
        SystemFileSystem.sink(Path(directory, ".$name.part")).buffered().use { it.write(content, 0, 4_000) }
        writeWhole(
            Path(directory, ".$name.part.json"),
            """{"url": "x", "checksum": "sha256:$sum", "etag": {"weak": "v1"}}""",
        )

        val path =
            download(directory, file = DumpFile(name, null, sha256 = sum), timeout = true) { serve(it) }.run()

        readBytes(path) shouldBe content
        asked.single().headers[HttpHeaders.Range] shouldBe "bytes=4000-"
        asked.single().headers[HttpHeaders.IfRange] shouldBe null
    }

    @Test
    fun `a range past the end is the whole file when the server says the file is that long`() = runTest {
        for ([length, requests] in listOf(content.size to 1, content.size - 1 to 2)) {
            val directory = temporaryDirectory("download")
            leftOver(directory, content.size, etag = ETAG)
            asked.clear()

            val path =
                download(directory) { request ->
                        if (request.headers[HttpHeaders.Range] == null) {
                            serve(request)
                        } else {
                            respond(
                                "",
                                HttpStatusCode.RequestedRangeNotSatisfiable,
                                headersOf(HttpHeaders.ContentRange, "bytes */$length"),
                            )
                        }
                    }
                    .run()

            readBytes(path) shouldBe content
            asked.size shouldBe requests
        }
    }

    @Test
    fun `a part answered with no range starts over`() = runTest {
        val directory = temporaryDirectory("download")
        leftOver(directory, 4_000, etag = ETAG)
        var first = true

        val path =
            download(directory) { request ->
                    if (first) {
                        first = false
                        respond(ByteArray(0), HttpStatusCode.PartialContent)
                    } else {
                        serve(request)
                    }
                }
                .run()

        readBytes(path) shouldBe content
        asked.map { it.headers[HttpHeaders.Range] } shouldBe listOf("bytes=4000-", null)
    }

    @Test
    fun `an answer that is neither a success nor a failure is refused with its status`() = runTest {
        val refused =
            shouldThrow<WikiError.Transport.Refused> {
                download(temporaryDirectory("download")) { respond("", HttpStatusCode.NotModified) }.run()
            }

        refused.status shouldBe 304
        refused.detail shouldBe "the dump server answered 304 Not Modified"
    }

    @Test
    fun `a failure that is not the connection's ends the download as it is`() = runTest {
        shouldThrow<IllegalArgumentException> {
                download(temporaryDirectory("download"), RetryPolicy(maxRetries = 3)) {
                        throw IllegalArgumentException("the engine broke")
                    }
                    .run()
            }
            .message shouldBe "the engine broke"
        asked.size shouldBe 1
    }

    @Test
    fun `a connection that cannot be made is tried again`() = runTest {
        var first = true

        val path =
            download(temporaryDirectory("download"), RetryPolicy(maxRetries = 1)) { request ->
                    if (first) {
                        first = false
                        throw IOException("connection refused")
                    }
                    serve(request)
                }
                .run()

        readBytes(path) shouldBe content
        asked.size shouldBe 2
    }

    @Test
    fun `a server error that lasts is raised once the retries are spent`() = runTest {
        shouldThrow<WikiError.Transport.ServerError> {
            download(temporaryDirectory("download"), RetryPolicy(maxRetries = 1)) {
                    respond("", HttpStatusCode.InternalServerError)
                }
                .run()
        }
        asked.size shouldBe 2
    }

    private fun download(
        directory: Path,
        retry: RetryPolicy = RetryPolicy.NONE,
        mirror: String? = null,
        file: DumpFile =
            DumpFile(name, content.size.toLong(), sha256 = SHA256().digest(content).toHexString()),
        timeout: Boolean = false,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): ResumableDownload {
        val engine = MockEngine { request ->
            asked += request
            handler(request)
        }
        val dumps =
            WikimediaDumps(
                HttpClient(engine) { if (timeout) install(HttpTimeout) },
                UserAgent("TestBot", "1.0", "https://example.org"),
                retry,
                mirror = mirror,
            )
        val release = DumpRelease("w", DumpSet.Export.CURRENT, LocalDate(2026, 11, 1), listOf(file))
        return ResumableDownload(dumps, release, file, directory, silence = 300.milliseconds)
    }

    /**
     * What a dump server answers [request] with: [bytes], from where its `Range` asks when [ranges] and its
     * `If-Range` still names this version, up to [upTo] bytes of it before the connection drops.
     */
    private fun MockRequestHandleScope.serve(
        request: HttpRequestData,
        bytes: ByteArray = content,
        ranges: Boolean = true,
        upTo: Int = Int.MAX_VALUE,
    ): HttpResponseData {
        val asked =
            request.headers[HttpHeaders.Range]?.removePrefix("bytes=")?.removeSuffix("-")?.toIntOrNull()
        val current = request.headers[HttpHeaders.IfRange]?.let { it == ETAG } ?: true
        val start = if (ranges && current) asked ?: 0 else 0
        val body = bytes.copyOfRange(start, start + minOf(bytes.size - start, upTo))
        val headers =
            if (start > 0) {
                headersOf(
                    HttpHeaders.ContentRange to listOf("bytes $start-${bytes.size - 1}/${bytes.size}"),
                    HttpHeaders.ETag to listOf(ETAG),
                )
            } else {
                headersOf(HttpHeaders.ETag, ETAG)
            }
        return respond(body, if (start > 0) HttpStatusCode.PartialContent else HttpStatusCode.OK, headers)
    }

    /** What an earlier try of the same file would leave: its first [bytes] bytes, and the note about them. */
    private suspend fun leftOver(directory: Path, bytes: Int, etag: String) {
        SystemFileSystem.sink(Path(directory, ".$name.part")).buffered().use { it.write(content, 0, bytes) }
        val sum = SHA256().digest(content).toHexString()
        writeWhole(
            Path(directory, ".$name.part.json"),
            """{"url": "x", "checksum": "sha256:$sum", "etag": ${JsonPrimitive(etag)}}""",
        )
        SystemFileSystem.sink(Path(directory, "unrelated.txt")).buffered().use { it.writeString("kept") }
    }

    private fun Collection<Path>.shouldBeEmptyOfParts() =
        map { it.name }.filter { it.endsWith(".part") } shouldBe emptyList()

    private companion object {
        const val ETAG = "\"v1\""
    }
}

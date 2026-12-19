package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.OutgoingContent
import io.ktor.http.takeFrom
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/**
 * The HTTP a test sends and the answers it got, kept in a file, so that a test recorded once against a real
 * wiki runs again without the network.
 *
 * A cassette is an HTTP engine, handed to a client as any engine is, so everything the client sends goes
 * through it: logging in, `api.php`, uploads, and the REST services the client reaches directly. The client
 * builds its own HTTP stack on the engine as it would in production, with its cookies, timeouts and OAuth
 * headers.
 *
 * ```
 * val cassette = Cassette.auto(Path("src/jvmTest/resources/cassettes/edit.json"))
 * WikiClient(config, credentials, engine = cassette.engine()).use { client ->
 *     val wiki = client.wiki(endpoint)
 *     wiki.pages.edit(wiki.ref("Sandbox")) { text = "Hello"; summary = "test" }
 * }
 * cassette.save()
 * cassette.close()
 * ```
 *
 * The first run records, since the file does not exist yet; every run after replays. Delete the file to
 * record again.
 *
 * **Matching.** A request is answered with the response recorded for the same method, scheme, host, port and
 * path, and the same parameters, from the query, the form or the multipart body, whatever their order. Some
 * parameters change from run to run without changing what is asked, and are left out of the comparison and
 * out of the file: `maxlag`, `origin`, `curtimestamp`, `password`, `lgpassword`, `retype`, `oldpassword`, and
 * every parameter whose name ends in `token`. Headers are not compared, so neither is an OAuth
 * `Authorization` header. A file sent in a multipart body is compared by its part name, file name, size and
 * SHA-256, and only those are kept, never its bytes; any other body by its text. A request asked more than
 * once is answered with each recorded answer in turn, in the order they were recorded. A request with no
 * recorded answer left fails with an [AssertionError] that names it and the recorded request nearest to it.
 * On JavaScript the transport counts that error as a failed connection, so a call through it retries and then
 * fails with the error as its cause.
 *
 * **Secrets.** Nothing secret is written. The parameters above are left out; no request header is kept, so no
 * `Authorization` or `Cookie`; of the response headers only `Location` and `Retry-After` are kept, and the
 * content type, so no `Set-Cookie`. In a JSON answer, a string field whose name ends in `token`, such as
 * `query.tokens.csrftoken`, becomes `[redacted]+\`, and one named `password`, `lgpassword`, `retype` or
 * `oldpassword` becomes `[redacted]`. The `+\` an anonymous session is given in place of a token is no secret
 * and is kept as it was, so a replayed token still tells the client whether the session was logged in. An
 * anonymous session is named by the address it came from; the cassette writes `192.0.2.1` in its place, in
 * that answer and in every later one, and hands the client the same, so `wiki.identity.name` is `192.0.2.1`
 * while recording as it is on replay.
 *
 * **The file.** JSON, written with two-space indentation, one entry per request in the order the answers
 * came: the request's method, URL and sorted parameters, and the response's status, kept headers, content
 * type and body. A JSON body is kept as JSON, other text as text, and anything else in base64, so a recording
 * reads and diffs as well as the answers it holds.
 *
 * Event streams cannot be recorded, since a stream never ends; a request for one fails while recording.
 *
 * Works on every platform; on JavaScript in Node only, which has a filesystem.
 */
public class Cassette
private constructor(
    /** The file the cassette was read from, or that [save] writes. */
    public val path: Path,
    private val live: HttpClient?,
    private val tape: List<Interaction>,
) : AutoCloseable {

    /** Whether requests go on to the network and are recorded, rather than answered from [path]. */
    public val isRecording: Boolean
        get() = live != null

    private val mutex = Mutex()

    private val recorded = mutableListOf<Interaction>()

    private val addresses = AnonymousAddresses()

    private val unplayed: Map<RecordedRequest, ArrayDeque<RecordedResponse>> =
        tape.groupBy({ it.request }, { it.response }).mapValues { ArrayDeque(it.value) }

    private val engine: MockEngine = MockEngine { request ->
        if (live != null) record(live, request) else replay(request)
    }

    /**
     * The engine to build a client on, such as `WikiClient(config, credentials, engine = cassette.engine())`.
     * Every call gives the same one, so several clients may share a cassette. A client built on it leaves it
     * open when closed; [close] closes it.
     */
    public fun engine(): HttpClientEngine = engine

    /**
     * Writes what was recorded so far to [path], creating its directory, replacing any file there. A
     * replaying cassette has nothing to write, and leaves the file as it is.
     *
     * Call it once the test has done what it records. A cassette closed without it writes nothing, so a test
     * that fails while recording leaves no partial file for the next run to replay.
     */
    public suspend fun save() {
        if (live == null) return
        val text = mutex.withLock { encodeCassette(recorded) }
        path.parent?.let { SystemFileSystem.createDirectories(it) }
        SystemFileSystem.sink(path).buffered().use { it.writeString(text) }
    }

    /**
     * Closes the engine, and the client a recording cassette sends with. An engine handed to [record] is not
     * closed, as it was the caller's.
     */
    override fun close() {
        engine.close()
        live?.close()
    }

    private suspend fun MockRequestHandleScope.record(
        live: HttpClient,
        request: HttpRequestData,
    ): HttpResponseData {
        if (request.headers[HttpHeaders.Accept] == EVENT_STREAM) {
            throw UnsupportedOperationException(
                "a cassette cannot record the event stream at ${request.url}, since a stream never ends"
            )
        }
        val sent = request.body.toByteArray()
        val response = live.request {
            method = request.method
            url.takeFrom(request.url)
            request.headers.forEach { name, values ->
                if (name.isForwardedRequestHeader()) headers.appendAll(name, values)
            }
            request.getCapabilityOrNull(HttpTimeoutCapability)?.let { asked ->
                timeout {
                    requestTimeoutMillis = asked.requestTimeoutMillis
                    connectTimeoutMillis = asked.connectTimeoutMillis
                    socketTimeoutMillis = asked.socketTimeoutMillis
                }
            }
            if (request.body !is OutgoingContent.NoContent) {
                setBody(ByteArrayContent(sent, request.body.contentType))
            }
        }
        val contentType = response.headers[HttpHeaders.ContentType]
        val received = response.bodyAsBytes()
        val bytes = mutex.withLock { addresses.disguised(received, contentType?.let(ContentType::parse)) }
        val answer =
            RecordedResponse(
                response.status.value,
                KEPT_RESPONSE_HEADERS.mapNotNull { name -> response.headers[name]?.let { name to it } },
                contentType,
                bodyOf(bytes, contentType?.let(ContentType::parse)),
            )
        mutex.withLock { recorded += Interaction(recordedRequestOf(request, sent), answer) }
        val passed = Headers.build {
            response.headers.forEach { name, values ->
                if (name.isForwardedResponseHeader()) appendAll(name, values)
            }
        }
        return respond(bytes, response.status, passed)
    }

    private suspend fun MockRequestHandleScope.replay(request: HttpRequestData): HttpResponseData {
        val asked = recordedRequestOf(request, request.body.toByteArray())
        val answer =
            mutex.withLock { unplayed[asked]?.removeFirstOrNull() }
                ?: throw AssertionError(missed(asked, tape.map { it.request }, path.toString()))
        val headers = Headers.build {
            answer.contentType?.let { append(HttpHeaders.ContentType, it) }
            answer.headers.forEach { [name, value] -> append(name, value) }
        }
        return respond(bytesOf(answer.body), HttpStatusCode.fromValue(answer.status), headers)
    }

    /** Making cassettes. */
    public companion object {

        /**
         * A cassette that sends every request on through [engine], this platform's own unless given, and
         * records each answer, for [save] to write to [path]. A file already at [path] is replaced when it is
         * saved.
         */
        public fun record(path: Path, engine: HttpClientEngine? = null): Cassette {
            val live = if (engine != null) HttpClient(engine, LIVE_CLIENT) else HttpClient(LIVE_CLIENT)
            return Cassette(path, live, emptyList())
        }

        /**
         * A cassette that answers every request from the file at [path], and never reaches the network.
         *
         * @throws IllegalArgumentException when the file is not a cassette.
         */
        public fun replay(path: Path): Cassette {
            val text = SystemFileSystem.source(path).buffered().use { it.readString() }
            return Cassette(path, null, decodeCassette(text, path.toString()))
        }

        /**
         * A cassette that replays the file at [path] when there is one, and otherwise records through
         * [engine], this platform's own unless given, as [record] does.
         */
        public fun auto(path: Path, engine: HttpClientEngine? = null): Cassette =
            if (SystemFileSystem.exists(path)) replay(path) else record(path, engine)

        private const val EVENT_STREAM = "text/event-stream"

        /**
         * The client a recording cassette sends with. Redirects reach the client being recorded, so each hop
         * is recorded, and a status is an answer to record rather than a failure. It waits as long as a
         * client [WikiHttpClient] makes, unless the request it sends on asks for another time.
         */
        private val LIVE_CLIENT: HttpClientConfig<*>.() -> Unit = {
            followRedirects = false
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = WikiHttpClient.DEFAULT_TIMEOUT.inWholeMilliseconds
                connectTimeoutMillis = WikiHttpClient.DEFAULT_TIMEOUT.inWholeMilliseconds
                socketTimeoutMillis = WikiHttpClient.DEFAULT_TIMEOUT.inWholeMilliseconds
            }
        }

        /** The response headers the client reads, and so the only ones a cassette keeps. */
        private val KEPT_RESPONSE_HEADERS = listOf(HttpHeaders.Location, HttpHeaders.RetryAfter)

        /** The headers that describe the bytes on the wire rather than the body, which is passed on whole. */
        private val FRAMING_HEADERS =
            setOf(HttpHeaders.ContentLength, HttpHeaders.ContentEncoding, HttpHeaders.TransferEncoding).map {
                it.lowercase()
            }

        private fun String.isForwardedRequestHeader(): Boolean =
            !HttpHeaders.isUnsafe(this) && !equals(HttpHeaders.ContentType, ignoreCase = true)

        private fun String.isForwardedResponseHeader(): Boolean = lowercase() !in FRAMING_HEADERS
    }
}

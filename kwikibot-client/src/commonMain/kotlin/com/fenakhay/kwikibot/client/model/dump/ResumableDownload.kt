package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.internal.ioDispatcher
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.identifyAs
import com.fenakhay.kwikibot.net.transport.excerpt
import com.fenakhay.kwikibot.net.transport.statusFailure
import com.fenakhay.kwikibot.net.transport.transportFailure
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.pluginOrNull
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.kotlincrypto.core.digest.Digest

/**
 * Downloads one file of a release into a directory, resuming what an earlier try left, and moves it into
 * place only once it hashes to what the release says.
 *
 * What has arrived so far is kept in `.<name>.part`, beside a `.<name>.part.json` saying where it came from
 * and what it must hash to. A later try hashes what is there, asks only for the rest with a `Range` request,
 * and starts over when the server sends the whole file instead or the file it would send is no longer the one
 * the part began as. A connection that drops is tried again as [WikimediaDumps.retry] says, and the count of
 * tries starts over whenever a connection brought something, since a download of hours drops more than a few
 * times. A connection that goes quiet for [silence] counts as dropped: the engines' own socket timeouts do
 * not work on every platform.
 *
 * A file whose sum is wrong after a resumed download, or one that came from a mirror, is downloaded once more
 * from the start from the dump server itself; wrong again, it is refused.
 *
 * @param dumps the server, and the client, user agent and retries to download with.
 * @param release the release the file belongs to.
 * @param file the file to download.
 * @param directory where the file goes, under its own name.
 * @param clock what the note beside a part says it was started at.
 * @param silence how long a connection may go without sending anything.
 */
internal class ResumableDownload(
    private val dumps: WikimediaDumps,
    private val release: DumpRelease,
    private val file: DumpFile,
    private val directory: Path,
    private val clock: Clock = Clock.System,
    private val silence: Duration = DEFAULT_SILENCE,
) {
    private val checksum = Checksum.of(file)
    private val target = Path(directory, file.name)
    private val part = Path(directory, ".${file.name}.part")
    private val sidecar = Path(directory, ".${file.name}.part.json")

    private var digest: Digest = checksum.digest()
    private var received = 0L
    private var etag: String? = null
    private var primary = dumps.mirror == null
    private var resumed = false
    private var restarts = 0

    /**
     * Downloads the file, telling [progress] how many of its bytes are here as they arrive, and gives where
     * it now is.
     *
     * @throws WikiError.Transport.Refused when the server refuses it, or it does not hash to its sum twice.
     */
    suspend fun run(progress: (Long) -> Unit = {}): Path {
        SystemFileSystem.createDirectories(directory)
        resume()
        while (true) {
            transferWithRetries(progress)
            if (checksum.matches(digest)) {
                SystemFileSystem.atomicMove(part, target)
                SystemFileSystem.delete(sidecar, mustExist = false)
                return target
            }
            val again = resumed || !primary
            discard()
            if (!again) throw refusal("${file.name} does not hash to its sum, $checksum")
            primary = true
            resumed = false
        }
    }

    /** Picks up what an earlier try left, when it was downloading the same file; otherwise starts afresh. */
    private suspend fun resume() {
        val state =
            readSmall(sidecar)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val same = state?.get(CHECKSUM)?.jsonPrimitive?.contentOrNull == checksum.toString()
        val have = sizeOf(part)
        if (!same || have == null || !fits(have)) {
            discard()
        } else {
            withContext(ioDispatcher) { hashFile(part, digest) }
            received = have
            resumed = have > 0
            etag = state.get(ETAG)?.jsonPrimitive?.contentOrNull
        }
        remember()
    }

    /** Whether a part of [have] bytes can be part of this file at all. */
    private fun fits(have: Long): Boolean = file.size == null || have <= file.size

    /** Sends requests until the whole file is here, waiting between them as [WikimediaDumps.retry] says. */
    private suspend fun transferWithRetries(progress: (Long) -> Unit) {
        var attempt = 0
        while (true) {
            val before = received
            val outcome = runCatching { transfer(progress) }
            val failure =
                outcome.exceptionOrNull()?.let {
                    it as? WikiError.Transport ?: transportFailure(urlOf(), it) ?: throw it
                }
            if (failure == null && outcome.getOrDefault(false)) return
            if (failure != null) {
                if (received > before) attempt = 0
                if (!failure.isTransient || attempt >= dumps.retry.maxRetries) throw failure
                attempt++
                delay(
                    dumps.retry.delayFor(attempt, (failure as? WikiError.Transport.RateLimited)?.retryAfter)
                )
            }
        }
    }

    /**
     * One request for what is still missing, and its answer written down. Gives `true` once the file is
     * whole, and `false` when the answer says to ask again: from the start, or from the dump server rather
     * than the mirror.
     */
    private suspend fun transfer(progress: (Long) -> Unit): Boolean {
        val url = urlOf()
        return dumps.client
            .prepareGet(url) {
                identifyAs(dumps.userAgent)
                header(HttpHeaders.AcceptEncoding, IDENTITY)
                if (received > 0) {
                    header(HttpHeaders.Range, "bytes=$received-")
                    etag?.let { header(HttpHeaders.IfRange, it) }
                }
                if (dumps.client.pluginOrNull(HttpTimeout) != null) {
                    timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
                }
            }
            .execute { response -> answer(response, url, progress) }
    }

    /** What to do with [response], as the class says. */
    private suspend fun answer(response: HttpResponse, url: String, progress: (Long) -> Unit): Boolean =
        when (response.status) {
            HttpStatusCode.PartialContent ->
                if (rangeStart(response) == received) {
                    keep(response)
                    resumed = true
                    receive(response.bodyAsChannel(), url, progress)
                } else {
                    restart()
                    false
                }

            HttpStatusCode.OK -> {
                if (received > 0) restart()
                keep(response)
                receive(response.bodyAsChannel(), url, progress)
            }

            HttpStatusCode.RequestedRangeNotSatisfiable -> {
                val whole =
                    response.headers[HttpHeaders.ContentRange]?.substringAfterLast('/')?.toLongOrNull()
                if (whole != received) restart()
                whole == received
            }

            else ->
                if (response.status == HttpStatusCode.NotFound && !primary) {
                    primary = true
                    restart()
                    false
                } else {
                    throw statusFailure(url, response, response.excerpt()) ?: unexpected(url, response)
                }
        }

    /** Where the file is asked for: the mirror, unless it has been given up on. */
    private fun urlOf(): String = dumps.urlOf(release, file, primary)

    /** Notes which version of the file the part now holds, for a later request to ask for only that one. */
    private suspend fun keep(response: HttpResponse) {
        val tag = response.headers[HttpHeaders.ETag]
        if (tag != null && tag != etag) {
            etag = tag
            remember()
        }
    }

    /** Appends what [channel] sends to the part, as it comes. */
    private suspend fun receive(channel: ByteReadChannel, url: String, progress: (Long) -> Unit): Boolean {
        val buffer = ByteArray(CHUNK)
        withContext(ioDispatcher) {
            SystemFileSystem.sink(part, append = true).buffered().use { sink ->
                while (true) {
                    val read =
                        withTimeoutOrNull(silence) { channel.readAvailable(buffer, 0, buffer.size) }
                            ?: run {
                                sink.flush()
                                throw WikiError.Transport.Timeout(url)
                            }
                    if (read < 0) break
                    append(sink, buffer, read, url)
                    progress(received)
                }
            }
        }
        if (file.size != null && received < file.size) {
            throw WikiError.Transport.Unreachable(url, IllegalStateException("the connection ended early"))
        }
        return true
    }

    private fun append(sink: Sink, buffer: ByteArray, read: Int, url: String) {
        if (file.size != null && received + read > file.size) {
            throw refusal("${file.name} is longer than the ${file.size} bytes its release gives", url)
        }
        sink.write(buffer, 0, read)
        digest.update(buffer, 0, read)
        received += read
    }

    /**
     * Throws away what has arrived, so the next request asks for the whole file; a server that keeps sending
     * what was not asked for is refused after a few of these.
     */
    private suspend fun restart() {
        if (++restarts > MAX_RESTARTS) throw refusal("the server keeps sending a part that was not asked for")
        SystemFileSystem.delete(part, mustExist = false)
        digest = checksum.digest()
        received = 0
        resumed = false
        etag = null
        remember()
    }

    /** Throws away what has arrived and what was noted about it. */
    private fun discard() {
        SystemFileSystem.delete(part, mustExist = false)
        SystemFileSystem.delete(sidecar, mustExist = false)
        digest = checksum.digest()
        received = 0
        etag = null
    }

    /** Writes down where the part comes from and what it must hash to, before anything is written to it. */
    private suspend fun remember() {
        val state = buildJsonObject {
            put(URL, urlOf())
            put(CHECKSUM, checksum.toString())
            file.size?.let { put(SIZE, it) }
            etag?.let { put(ETAG, it) }
            put(STARTED, clock.now().toString())
        }
        writeWhole(sidecar, state.toString())
    }

    private fun rangeStart(response: HttpResponse): Long? =
        response.headers[HttpHeaders.ContentRange]
            ?.substringAfter("bytes ", "")
            ?.substringBefore('-')
            ?.toLongOrNull()

    private fun refusal(detail: String, url: String = urlOf()): WikiError.Transport.Refused =
        WikiError.Transport.Refused(HttpStatusCode.OK.value, url, detail)

    private fun unexpected(url: String, response: HttpResponse): WikiError =
        WikiError.Transport.Refused(response.status.value, url, "the dump server answered ${response.status}")

    internal companion object {
        /** How long a download may go without receiving anything before it is tried again. */
        val DEFAULT_SILENCE: Duration = 2.minutes

        private const val CHUNK = 1024 * 1024
        private const val MAX_RESTARTS = 3
        private const val IDENTITY = "identity"
        private const val URL = "url"
        private const val CHECKSUM = "checksum"
        private const val SIZE = "size"
        private const val ETAG = "etag"
        private const val STARTED = "startedAt"
    }
}

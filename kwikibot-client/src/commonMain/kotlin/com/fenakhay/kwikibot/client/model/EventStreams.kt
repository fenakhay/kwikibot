package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.identifyAs
import com.fenakhay.kwikibot.net.transport.excerpt
import com.fenakhay.kwikibot.net.transport.statusFailure
import com.fenakhay.kwikibot.net.transport.transportFailure
import com.fenakhay.kwikibot.protocol.decode.flag
import com.fenakhay.kwikibot.protocol.decode.int
import com.fenakhay.kwikibot.protocol.decode.long
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.decode.time
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.pluginOrNull
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.exhausted
import io.ktor.utils.io.readByte
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * One change, as the public event stream reports it.
 *
 * Wikimedia's stream carries every wiki at once, which is why [wiki] is on every event: a bot watching one
 * project has to filter, and filtering on the wrong field means acting on another wiki's edits.
 */
public data class WikiEvent(
    /** The database name of the wiki it happened on: `enwiktionary`. */
    val wiki: String,
    /** `edit`, `new`, `log`, `categorize`. */
    val type: String,
    /** The full title, with its namespace prefix. */
    val title: String,
    /** The namespace number, since the stream sends the number and not the name. */
    val namespace: Int,
    /** Who made the change, absent where the stream withheld it. */
    val user: String?,
    /** The edit summary or log reason. */
    val comment: String?,
    /** When it happened, as the stream reported it. */
    val timestamp: Instant?,
    /** The revision the change produced, absent on a log event. */
    val revisionId: Long? = null,
    /** The revision it was made from, absent on a page creation. */
    val previousRevisionId: Long? = null,
    /** Whether it was flagged a bot edit. */
    val isBot: Boolean = false,
    /** Whether the editor marked it minor. */
    val isMinor: Boolean = false,
    /**
     * The position in the stream this event was at.
     *
     * Kept so a bot that stops can resume from where it left off instead of from now, which is the difference
     * between missing an hour of edits and not.
     */
    val offset: String? = null,
) {
    /** Whether the event is from [wiki] and in one of [namespaces]. */
    public fun matches(wiki: String, namespaces: Set<Int> = emptySet()): Boolean =
        this.wiki == wiki && (namespaces.isEmpty() || namespace in namespaces)
}

/**
 * The live feed of changes across Wikimedia wikis.
 *
 * Server-sent events: one long-lived HTTP response that never finishes, with events separated by blank lines.
 * The framing is handled here rather than by a plugin, because it is a dozen lines and doing it in the open
 * makes the stream testable without a server.
 *
 * ```
 * EventStreams(client, userAgent).recentChanges()
 *     .filter { it.matches("enwiktionary", setOf(0)) }
 *     .collect { … }
 * ```
 *
 * The flow does not end on its own. Cancel the collecting coroutine to stop it. The server closes every
 * connection after about fifteen minutes, so a close is routine: the flow reconnects from the last event it
 * read, waiting as [RetryPolicy] says, and an event around a reconnect can arrive twice. A stream with
 * nothing to say costs no retries: a connection that answered and then went silent, that was closed after
 * saying anything at all, or that the network cut off after it had sent keep-alives, is reconnected to for as
 * long as it takes. A connection that delivered an event starts the count again. One that keeps failing
 * otherwise surfaces as a [WikiError.Transport] once the retries are spent, so a caller cannot mistake a
 * network failure for a quiet wiki, and a refusal surfaces at once.
 *
 * A stream holds no request permit, since it would keep one of the client's few for as long as it runs.
 */
public class EventStreams(
    private val client: HttpClient,
    private val userAgent: UserAgent,
    private val baseUrl: String = WIKIMEDIA,
) {

    private var retry: RetryPolicy = RetryPolicy()

    /**
     * A stream that reconnects as [retry] says, rather than as the default policy does.
     *
     * @param client the client to connect through.
     * @param userAgent who to say is asking.
     * @param retry how often to try again, and how long to wait, when a connection fails.
     * @param baseUrl where the streams are served.
     */
    public constructor(
        client: HttpClient,
        userAgent: UserAgent,
        retry: RetryPolicy,
        baseUrl: String = WIKIMEDIA,
    ) : this(client, userAgent, baseUrl) {
        this.retry = retry
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Recent changes, as they happen.
     *
     * @param since where to resume from: a previous [WikiEvent.offset], or an ISO 8601 timestamp. `null`
     *   starts from now.
     */
    public fun recentChanges(since: String? = null): Flow<WikiEvent> = events("recentchange", since)

    /** Page creations, as they happen. */
    public fun pageCreations(since: String? = null): Flow<WikiEvent> = events("page-create", since)

    /**
     * The raw events of one stream.
     *
     * Exposed because Wikimedia adds streams faster than any library can name them.
     */
    public fun events(stream: String, since: String? = null): Flow<WikiEvent> = channelFlow {
        val url = "$baseUrl/v2/stream/$stream"
        var position = since
        var failures = 0

        while (true) {
            val connection = Connection()
            val failure = runCatching {
                connect(url, position, connection) { event, offset ->
                    connection.received = true
                    offset?.let { position = it }
                    event?.let { send(it) }
                }
            }
                .fold(
                    onSuccess = { null },
                    onFailure = { it as? WikiError.Transport ?: transportFailure(url, it) ?: throw it },
                )

            if (failure != null && !failure.isTransient) throw failure
            if (connection.received) failures = 0 else if (!connection.isQuiet(failure)) failures++
            if (failures > retry.maxRetries) throw failure ?: WikiError.Transport.Unreachable(url)
            val retryAfter = (failure as? WikiError.Transport.RateLimited)?.retryAfter
            delay(retry.delayFor(failures.coerceAtLeast(1), retryAfter))
        }
    }
        .buffer(Channel.RENDEZVOUS)

    /** What one connection has shown of the server. */
    private class Connection {
        /** The server answered with success. */
        var answered = false

        /** It sent something, if only a keep-alive. */
        var spoke = false

        /** It delivered an event. */
        var received = false

        /**
         * Whether it ended the way a healthy stream with nothing to report does: closed after saying
         * something, timed out after answering, or cut off by the network after its keep-alives showed it was
         * there.
         */
        fun isQuiet(failure: WikiError.Transport?): Boolean =
            when (failure) {
                null -> spoke
                is WikiError.Transport.Timeout -> answered
                is WikiError.Transport.Unreachable -> answered && spoke
                else -> false
            }
    }

    /** One connection, resuming from [position], until the server closes it. */
    private suspend fun connect(
        url: String,
        position: String?,
        connection: Connection,
        emit: suspend (WikiEvent?, String?) -> Unit,
    ) {
        client
            .prepareGet(url) {
                identifyAs(userAgent)
                header(HttpHeaders.Accept, "text/event-stream")
                header(HttpHeaders.CacheControl, "no-cache")
                when {
                    position == null -> Unit
                    position.startsWith(OFFSET_START) -> header(LAST_EVENT_ID, position)
                    else -> parameter("since", position)
                }
                if (client.pluginOrNull(HttpTimeout) != null) {
                    timeout {
                        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                        socketTimeoutMillis = SILENT_FOR.inWholeMilliseconds
                    }
                }
            }
            .execute { response ->
                if (!response.status.isSuccess()) {
                    statusFailure(url, response, response.excerpt())?.let { throw it }
                }
                connection.answered = true
                readEvents(response.bodyAsChannel(), connection, emit)
            }
    }

    /**
     * Reads the server-sent-event framing off a channel.
     *
     * The format is one field per line, a blank line ending an event. Everything else — comment lines
     * starting with a colon, which the server sends as a keep-alive, and unrecognised fields — is ignored
     * rather than treated as an error.
     *
     * An event with no blank line after it is not emitted. That is the specified behaviour and the safe one:
     * a connection cut mid-event would otherwise deliver half a payload as though it were whole.
     *
     * [emit] takes each complete event, as `null` if it could not be read, and its offset, so that an
     * unreadable event still moves the position on. A line over [MAX_LINE_BYTES], or an event whose data runs
     * over [MAX_EVENT_CHARS], is read past rather than held, and the event counts as unreadable: a server
     * cannot make the client hold a payload of any size it likes.
     */
    private suspend fun readEvents(
        channel: ByteReadChannel,
        connection: Connection,
        emit: suspend (WikiEvent?, String?) -> Unit,
    ) {
        val data = StringBuilder()
        var id: String? = null
        var oversized = false
        val lines = LineReader(channel)

        while (true) {
            val line = lines.next() ?: return
            connection.spoke = true

            when {
                lines.overlong -> oversized = true
                line.isEmpty() -> {
                    if (oversized) emit(null, id)
                    else if (data.isNotEmpty()) emit(decode(data.toString(), id), id)
                    data.clear()
                    oversized = false
                }

                line.startsWith(":") -> Unit
                line.startsWith("id:") -> id = line.removePrefix("id:").trim()
                line.startsWith("data:") ->
                    if (data.length + line.length > MAX_EVENT_CHARS) {
                        oversized = true
                        data.clear()
                    } else if (!oversized) {
                        data.append(line.removePrefix("data:").trim())
                    }
                else -> Unit
            }
        }
    }

    /**
     * Turns one event payload into a [WikiEvent], or `null` if it is not one.
     *
     * A payload this library cannot read is skipped rather than thrown: the stream is public and shared, and
     * one malformed event is no reason to end a bot run that has been watching for hours.
     */
    private fun decode(payload: String, id: String?): WikiEvent? {
        val event = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null

        val meta = event.obj("meta")
        val title = event.string("title") ?: return null
        val revision = event.obj("revision")

        return WikiEvent(
            wiki = event.string("wiki") ?: meta?.string("domain").orEmpty(),
            type = event.string("type").orEmpty(),
            title = title,
            namespace = event.int("namespace") ?: 0,
            user = event.string("user"),
            comment = event.string("comment"),
            timestamp = event.long("timestamp")?.let { Instant.fromEpochSeconds(it) } ?: meta?.time("dt"),
            revisionId = revision?.long("new"),
            previousRevisionId = revision?.long("old"),
            isBot = event.flag("bot"),
            isMinor = event.flag("minor"),
            offset = id,
        )
    }

    /** Where Wikimedia serves the streams, and how long to wait before reconnecting. */
    public companion object {
        /** Wikimedia's public stream, which needs no credentials. */
        public const val WIKIMEDIA: String = "https://stream.wikimedia.org"

        private const val LAST_EVENT_ID = "Last-Event-ID"
        private const val OFFSET_START = "["

        /** How long a connection may say nothing, keep-alives included, before it counts as dead. */
        private val SILENT_FOR = 5.minutes
    }
}

/**
 * Reads a stream a line at a time, holding no line longer than [MAX_LINE_BYTES]: the rest of a longer one is
 * read past and dropped, and [overlong] says so.
 */
private class LineReader(private val channel: ByteReadChannel) {
    /** Whether the line [next] last gave was cut short. */
    var overlong: Boolean = false
        private set

    /** The next line without its line break, or `null` at the end of the stream. */
    suspend fun next(): String? {
        val bytes = Buffer()
        overlong = false
        while (!channel.exhausted()) {
            val byte = channel.readByte()
            if (byte == NEWLINE) return bytes.readString().removeSuffix("\r")
            if (bytes.size < MAX_LINE_BYTES) bytes.writeByte(byte) else overlong = true
        }
        return if (bytes.size == 0L && !overlong) null else bytes.readString().removeSuffix("\r")
    }
}

private const val NEWLINE = '\n'.code.toByte()

/** The longest line of a stream held, far beyond any event Wikimedia sends. */
private const val MAX_LINE_BYTES = 4L * 1024 * 1024

/** The most data one event may carry before it is passed over. */
private const val MAX_EVENT_CHARS = 4 * 1024 * 1024

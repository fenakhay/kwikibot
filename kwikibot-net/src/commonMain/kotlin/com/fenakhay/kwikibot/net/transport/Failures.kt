package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.serverWait
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readBuffer
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.io.readByteArray

/**
 * What [failure], thrown while a request to [url] was sent or its answer read, means, or `null` if it says
 * nothing about the connection: a cancellation, or a bug. Those are for the caller to pass on as they are.
 */
public fun transportFailure(url: String, failure: Throwable): WikiError.Transport? =
    when {
        failure is CancellationException || !isConnectionFailure(failure) -> null
        failure.isTimeout() -> WikiError.Transport.Timeout(url, failure)
        else -> WikiError.Transport.Unreachable(url, failure)
    }

/**
 * What a response means when its status says it failed, or `null` when its status does not.
 *
 * @param url where the request went.
 * @param response what came back.
 * @param body what the server answered, the start of which names the reason for a refusal.
 */
public fun statusFailure(url: String, response: HttpResponse, body: String = ""): WikiError.Transport? =
    when {
        response.status == HttpStatusCode.TooManyRequests ->
            WikiError.Transport.RateLimited(response.retryAfter())
        response.status.value >= HttpStatusCode.InternalServerError.value ->
            WikiError.Transport.ServerError(response.status.value, url)
        response.status.value >= HttpStatusCode.BadRequest.value ->
            WikiError.Transport.Refused(response.status.value, url, body.gist())
        else -> null
    }

/**
 * Whether this is one of the three timeouts the client applies: on connecting, on a silent socket, and on the
 * whole request. A channel hands on what closed it wrapped in a failure of its own, so a cause counts too.
 */
internal fun Throwable.isTimeout(): Boolean =
    generateSequence(this) { it.cause }
        .take(MAX_CAUSES)
        .any {
            it is HttpRequestTimeoutException || it is ConnectTimeoutException || it is SocketTimeoutException
        }

/** How long the server asked us to wait, when it said so in seconds rather than as a date. */
internal fun HttpResponse.retryAfter(): Duration? {
    val header = headers[HttpHeaders.RetryAfter] ?: return null
    val seconds = header.trim().toLongOrNull() ?: return null
    return if (seconds < 0) null else serverWait(seconds.seconds)
}

/**
 * Whether this failure came before the request left the client: no connection was made, so nothing reached
 * the wiki and even a write is safe to send again. A failure after connecting may have come after the wiki
 * acted on it.
 */
internal fun Throwable.failedToConnect(): Boolean =
    generateSequence(this) { it.cause }
        .take(MAX_CAUSES)
        .any { it is ConnectTimeoutException || simpleNameOf(it) in CONNECT_FAILURES }

private fun simpleNameOf(failure: Throwable): String? = failure::class.simpleName

/** What each platform's engine throws when it cannot connect at all. */
private val CONNECT_FAILURES =
    setOf("ConnectException", "UnknownHostException", "NoRouteToHostException", "UnresolvedAddressException")

/** The start of an error page as one line of text, without its markup. */
internal fun String.gist(): String = replace(MARKUP, " ").replace(WHITESPACE, " ").trim().take(MAX_DETAIL)

/** How far down its causes a failure is searched, since a chain can loop. */
private const val MAX_CAUSES = 8

/** How much of an error page goes into [WikiError.Transport.Refused.detail]. */
private const val MAX_DETAIL = 300

private val MARKUP = Regex("""<[^>]*>""")

private val WHITESPACE = Regex("""\s+""")

/**
 * The body of this response as text, read only up to [limit] bytes: a server cannot make the client hold an
 * answer of any size it likes.
 *
 * @param url where the request went, named by the failure.
 * @param limit the most bytes read.
 * @throws WikiError.Transport.Refused if the body is longer than [limit].
 */
public suspend fun HttpResponse.boundedText(url: String, limit: Long = MAX_ANSWER_BYTES): String {
    val bytes = bodyAsChannel().readBuffer(limit + 1).readByteArray()
    if (bytes.size > limit) {
        throw WikiError.Transport.Refused(status.value, url, "the answer is longer than $limit bytes")
    }
    return bytes.decodeToString()
}

/**
 * The start of this response's body as text, at most [limit] bytes of it, for saying why a request failed.
 * The rest is not read.
 *
 * @param limit the most bytes read.
 */
public suspend fun HttpResponse.excerpt(limit: Long = MAX_EXCERPT_BYTES): String =
    bodyAsChannel().readBuffer(limit).readByteArray().decodeToString()

/** The longest answer [boundedText] reads by default: far beyond any API answer, well within a heap. */
public const val MAX_ANSWER_BYTES: Long = 256L * 1024 * 1024

/** How much of a failed answer [excerpt] reads by default. */
public const val MAX_EXCERPT_BYTES: Long = 64L * 1024

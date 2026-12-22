package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.array
import com.fenakhay.kwikibot.net.cache.ResponseCache
import com.fenakhay.kwikibot.net.cache.scopedTo
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.net.identifyAs
import com.fenakhay.kwikibot.net.obj
import com.fenakhay.kwikibot.net.objects
import com.fenakhay.kwikibot.net.pageOrigin
import com.fenakhay.kwikibot.net.string
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.encodeURLParameter
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

private val log = KotlinLogging.logger("com.fenakhay.kwikibot.net.transport.KtorTransport")

/**
 * The Ktor-backed [MediaWikiTransport].
 *
 * Retries are handled here rather than by Ktor's retry plugin because two of the three conditions worth
 * retrying are invisible to it: MediaWiki reports replication lag and rate limiting inside a `200 OK` body,
 * not as a status code. Keeping all three in one loop also keeps the behaviour testable on virtual time.
 *
 * @param client the Ktor client to send with. The caller owns it and closes it. A request takes its slot from
 *   [throttle] first, then waits for room among the client's requests in flight; see [withRequestPermit].
 * @param endpoint which wiki's `api.php` to talk to.
 * @param userAgent identifies the bot, which Wikimedia policy requires.
 * @param throttle paces the requests. Share one per wiki.
 * @param retry how often and how long to wait before giving up.
 * @param maxlag the replication lag, in seconds, above which the wiki should defer our request. Wikimedia
 *   asks bots for 5; passing `null` omits the parameter, which only makes sense for a self-hosted wiki.
 * @param cache reuses responses the wiki said were reusable. Off by default.
 * @param listener sees every response the wiki sent, which is where its warnings are read. A cached answer is
 *   not shown to it again. It also hears how long each request took, the throttle's clock telling the time,
 *   and each failure and cache hit.
 */
public class KtorTransport(
    private val client: HttpClient,
    override val endpoint: ApiEndpoint,
    private val userAgent: UserAgent,
    private val throttle: Throttle = Throttle(),
    private val retry: RetryPolicy = RetryPolicy(),
    private val maxlag: Int? = DEFAULT_MAXLAG,
    cache: ResponseCache = ResponseCache.NONE,
    private val listener: TransportListener = TransportListener.NONE,
) : MediaWikiTransport {

    init {
        client.allowCredentials(endpoint)
    }

    private val cache: ResponseCache = cache.scopedTo(endpoint.apiUrl)

    private val json = Json { ignoreUnknownKeys = true }

    /** What a request from a web page on another site carries in its URL, and nothing anywhere else. */
    private val crossSite: List<Pair<String, String>> = corsParameters(pageOrigin(), endpoint)

    /** Held while the account's rate limits are being asked for, so they are asked for once. */
    private val learning = Mutex()

    /** Whether the wiki listed rate limits for the account, once it has been asked; `null` until then. */
    @Volatile private var limitsListed: Boolean? = null

    /**
     * Sends [request], or answers it from the cache. The cache is asked before the throttle, not after: a
     * cached answer costs the wiki nothing, so making the caller wait for a rate limit it is not going to use
     * would be pure delay. A request that needs the current answer skips the cache. The listener hears of the
     * request first, and may refuse it.
     */
    override suspend fun call(request: ApiRequest): JsonObject {
        listener.onSend(request)
        if (request.cacheable) {
            cache.get(request)?.let {
                listener.onCacheHit(request)
                return it
            }
        }

        val asked = throttle.timeSource.markNow()
        val body =
            try {
                answer(request)
            } catch (e: WikiError) {
                listener.onRequestFinished(request, asked.elapsedNow())
                listener.onFailure(request, e)
                throw e
            }
        listener.onRequestFinished(request, asked.elapsedNow())
        return body
    }

    /**
     * What the wiki answers [request] with, once it has been retried as often as it needs.
     *
     * Once the retries are spent, an error the wiki reported in its body is returned as the answer, so the
     * caller sees the read-only or database error itself. A write is retried only when the failure shows the
     * wiki did not act on it, such as a lag or rate-limit answer or a connection never made: after a timeout
     * or a server error it may already have been saved, and sending it again would save it twice. Each retry
     * is logged at INFO, since a run that spends its time waiting otherwise looks like a slow bot. A server
     * that asked for a wait is telling the whole client to slow down, not just this call, so the pause goes
     * through the throttle as well.
     */
    private suspend fun answer(request: ApiRequest): JsonObject {
        val params = withDefaults(request)
        var attempt = 0

        while (true) {
            throttle.acquire(request.kind, endpoint, RateLimits.actionOf(request))
            holdBackIfWithheld(request)

            val outcome = attemptOnce(request, params)
            adjustPace(outcome, request)
            if (outcome is Attempt.Done) {
                if (RateLimits.asksFor(request)) throttle.limit(endpoint, RateLimits.spacingsOf(outcome.body))
                listener.onResponse(request, outcome.body)
                if (request.cacheable) cache.put(request, outcome.body)
                return outcome.body
            }
            if (outcome is Attempt.Refused) throw outcome.error

            val deferral = outcome as Attempt.Deferred
            if (attempt >= retry.maxRetries || deferral.unsafeToRepeat(request)) {
                when (deferral) {
                    is Attempt.Deferred.Transient -> {
                        listener.onResponse(request, deferral.body)
                        return deferral.body
                    }
                    is Attempt.Deferred.Unanswered -> throw deferral.toError()
                }
            }

            attempt++
            val wait = retry.delayFor(attempt, deferral.retryAfter)
            log.info {
                "action=${request.action}: ${displayable(deferral.reason)}; retry $attempt of " +
                    "${retry.maxRetries} in $wait"
            }
            listener.onRetry(request, attempt, wait, deferral.reason)
            deferral.retryAfter?.let {
                throttle.penalize(it)
                listener.onPenalty(it)
            }
            delay(wait)
        }
    }

    /**
     * Throws [WriteWithheld] when [request] is a write to a wiki the [ReadOnlyWikis] in the context may only
     * read, or one the [BeforeWrite] in it no longer allows.
     */
    private suspend fun holdBackIfWithheld(request: ApiRequest) {
        if (!request.isWrite) return
        val context = currentCoroutineContext()
        if (context[ReadOnlyWikis]?.contains(endpoint) == true) {
            throw WriteWithheld(request, "was not sent: ${endpoint.server} is open here for reading only")
        }
        val before = context[BeforeWrite] ?: return
        if (!before.allows()) throw WriteWithheld(request)
    }

    /** Whether sending [request] again could make the wiki act on it twice. */
    private fun Attempt.Deferred.unsafeToRepeat(request: ApiRequest): Boolean =
        request.isWrite && this is Attempt.Deferred.Unanswered && mayHaveApplied

    /**
     * Spaces requests further apart after a rate limit or replication lag, and closer once one goes through.
     * A limit the wiki sets on the account is learned instead, and from then on only [request]'s action is
     * kept to it; when the wiki does not say what limits the action, every request slows down as for a `429`.
     */
    private suspend fun adjustPace(outcome: Attempt, request: ApiRequest) {
        when (outcome) {
            is Attempt.Deferred.RateLimited ->
                if (!outcome.byAccount || !learnLimits(request)) throttle.slowDown()
            is Attempt.Deferred.Lag -> throttle.slowDown()
            is Attempt.Done -> throttle.recover()
            else -> Unit
        }
    }

    /**
     * Whether [request]'s action is now kept to a limit the wiki sets on the account, asking the wiki for its
     * limits the first time. A request that comes while another is asking does not wait for the answer.
     */
    private suspend fun learnLimits(request: ApiRequest): Boolean {
        if (learning.tryLock()) {
            try {
                if (limitsListed == null) limitsListed = askForLimits()
            } finally {
                learning.unlock()
            }
        }
        return throttle.isLimited(endpoint, RateLimits.actionOf(request))
    }

    /**
     * Asks the wiki for the limits it sets on the account, which [answer] keeps to from then on, and says
     * whether it listed any. A wiki that fails to answer has listed none.
     */
    private suspend fun askForLimits(): Boolean {
        val spacings = runCatching {
            RateLimits.spacingsOf(call(RateLimits.REQUEST))
        }
            .getOrElse {
                if (it is CancellationException) throw it
                emptyMap()
            }
        log.info { "${endpoint.server} limits this account: ${RateLimits.describe(spacings)}" }
        return spacings.isNotEmpty()
    }

    private suspend fun attemptOnce(request: ApiRequest, params: List<Pair<String, String>>): Attempt {
        val answered = runCatching {
            client.withRequestPermit {
                val response = send(request, params)
                response to response.boundedText(endpoint.apiUrl)
            }
        }
        val [response, body] =
            answered.getOrElse { failure ->
                if (failure is CancellationException || !isConnectionFailure(failure)) throw failure
                return if (failure.isTimeout()) {
                    Attempt.Deferred.TimedOut(endpoint.apiUrl, failure)
                } else {
                    Attempt.Deferred.Network(endpoint.apiUrl, failure)
                }
            }
        return classify(response, body)
    }

    /**
     * What one answer calls for. A redirect the client did not follow, such as one from HTTPS to HTTP, is a
     * refusal however its body reads: what came back is not the wiki's answer.
     */
    private fun classify(response: HttpResponse, body: String): Attempt {
        statusDeferral(response)?.let {
            return it
        }
        if (response.status.value in REDIRECTS) {
            val target = response.headers[HttpHeaders.Location].orEmpty()
            return Attempt.Refused(
                WikiError.Transport.Refused(
                    response.status.value,
                    endpoint.apiUrl,
                    "redirect to $target".gist(),
                )
            )
        }

        val parsed = runCatching {
            json.parseToJsonElement(body).jsonObject
        }
            .getOrElse {
                return notJson(response, body)
            }

        return answered(parsed, response)
    }

    /**
     * What a [body] that is not JSON calls for. It comes from something between the client and MediaWiki.
     * After a 4xx it is a refusal, such as a block on the user agent or the address, or a URL with no API
     * behind it, and asking again gets the same answer. Otherwise it is a proxy error page or a captive
     * portal, which passes.
     */
    private fun notJson(response: HttpResponse, body: String): Attempt {
        if (response.status.isRefusal()) {
            return Attempt.Refused(
                WikiError.Transport.Refused(response.status.value, endpoint.apiUrl, body.gist())
            )
        }
        return Attempt.Deferred.Server(
            response.status.value,
            endpoint.apiUrl,
            response.retryAfter(),
        )
    }

    /** What an answer in JSON calls for: waiting out the error it reports, or handing it back. */
    private fun answered(body: JsonObject, response: HttpResponse): Attempt {
        val error = body.firstError() ?: return Attempt.Done(body)
        val code = error.string("code")
        return when {
            code == MAXLAG_CODE ->
                Attempt.Deferred.Lag(error.lagSeconds(), error.lagHost(), response.retryAfter())
            code == RATELIMIT_CODE -> Attempt.Deferred.RateLimited(response.retryAfter(), byAccount = true)
            code in TRANSIENT_CODES -> Attempt.Deferred.Transient(body, response.retryAfter(), code)
            else -> Attempt.Done(body)
        }
    }

    /** Failures the HTTP status alone is enough to classify. */
    private fun statusDeferral(response: HttpResponse): Attempt.Deferred? =
        when {
            response.status == HttpStatusCode.TooManyRequests ->
                Attempt.Deferred.RateLimited(response.retryAfter())

            response.status.value >= HttpStatusCode.InternalServerError.value ->
                Attempt.Deferred.Server(response.status.value, endpoint.apiUrl, response.retryAfter())

            else -> null
        }

    private suspend fun send(request: ApiRequest, params: List<Pair<String, String>>): HttpResponse {
        val useGet = !request.requiresPost && queryLength(params + crossSite) <= MAX_GET_LENGTH
        return if (useGet) {
            client.get(urlWith(params + crossSite)) {
                identifyAs(userAgent)
            }
        } else {
            client.submitForm(
                url = urlWith(crossSite),
                formParameters = Parameters.build { params.forEach { [k, v] -> append(k, v) } },
            ) {
                identifyAs(userAgent)
            }
        }
    }

    /** The endpoint's URL with [query] after it, or as it is when there is nothing to put there. */
    private fun urlWith(query: List<Pair<String, String>>): String =
        if (query.isEmpty()) endpoint.apiUrl else endpoint.apiUrl + "?" + query.encode()

    /** Adds the parameters every call needs, without letting a caller override the format. */
    private fun withDefaults(request: ApiRequest): List<Pair<String, String>> {
        val defaults = buildMap {
            putAll(request.params)
            putAll(DEFAULT_PARAMS)
            if (maxlag != null) put("maxlag", maxlag.toString())
        }
        return ApiRequest(defaults, request.kind).ordered()
    }

    private fun List<Pair<String, String>>.encode(): String =
        joinToString("&") { [key, value] ->
            "${key.encodeURLParameter()}=${value.encodeURLParameter()}"
        }

    private fun queryLength(params: List<Pair<String, String>>): Int =
        endpoint.apiUrl.length + params.encode().length

    /**
     * A 4xx that means the request will not be served, among the statuses below the 5xx that [statusDeferral]
     * has read by now. 408 Request Timeout, 425 Too Early and 429 Too Many Requests only mean "not now", so
     * they are not refusals.
     */
    private fun HttpStatusCode.isRefusal(): Boolean =
        value >= HttpStatusCode.BadRequest.value && value !in RETRYABLE_CLIENT_ERRORS

    /**
     * The first error the response reports, in either shape MediaWiki uses.
     *
     * `errorformat=plaintext` produces an `errors` array; the legacy format produces a single `error` object
     * with `info` instead of `text`. Both are read, because a wiki can be configured or proxied in ways that
     * change which one comes back.
     */
    private fun JsonObject.firstError(): JsonObject? = array("errors").objects().firstOrNull() ?: obj("error")

    /** The message of an error, under `text` in an `errors` entry and under `info` in an `error` object. */
    private fun JsonObject.errorText(): String = string("text") ?: string("info").orEmpty()

    /** How far behind the replica was, from a `maxlag` error's message: `0s` when it does not say. */
    private fun JsonObject.lagSeconds(): Duration {
        val lag = LAG_SECONDS.find(errorText())?.let { it.groupValues[1].toDoubleOrNull() }
        return (lag ?: 0.0).seconds
    }

    private fun JsonObject.lagHost(): String? = LAG_HOST.find(errorText())?.let { it.groupValues[1] }

    /** The result of one attempt: either a response, or a reason to try again. */
    private sealed interface Attempt {

        data class Done(val body: JsonObject) : Attempt

        /** The server will not serve the request, so there is nothing to retry. */
        data class Refused(val error: WikiError.Transport.Refused) : Attempt

        sealed interface Deferred : Attempt {
            val retryAfter: Duration?

            /** Why the request is being retried, for the log and the listener. */
            val reason: String

            /**
             * A deferral with no answer from the wiki to hand back, so it is raised once retries are spent.
             */
            sealed interface Unanswered : Deferred {
                /** The failure to raise once the retry budget is spent. */
                fun toError(): WikiError.Transport

                /** Whether the wiki may have acted on the request, so that a write is not safe to repeat. */
                val mayHaveApplied: Boolean
                    get() = false
            }

            data class Network(val url: String, val cause: Throwable) : Unanswered {
                override val mayHaveApplied: Boolean
                    get() = !cause.failedToConnect()

                override val reason: String
                    get() = "could not reach $url (${cause.message ?: cause::class.simpleName})"

                override val retryAfter: Duration?
                    get() = null

                override fun toError(): WikiError.Transport = WikiError.Transport.Unreachable(url, cause)
            }

            data class TimedOut(val url: String, val cause: Throwable) : Unanswered {
                override val mayHaveApplied: Boolean
                    get() = !cause.failedToConnect()

                override val reason: String
                    get() = "$url did not answer in time"

                override val retryAfter: Duration?
                    get() = null

                override fun toError(): WikiError.Transport = WikiError.Transport.Timeout(url, cause)
            }

            data class Server(
                val status: Int,
                val url: String,
                override val retryAfter: Duration?,
            ) : Unanswered {
                override val reason: String
                    get() = "the server answered HTTP $status"

                override val mayHaveApplied: Boolean
                    get() = true

                override fun toError(): WikiError.Transport = WikiError.Transport.ServerError(status, url)
            }

            data class RateLimited(override val retryAfter: Duration?, val byAccount: Boolean = false) :
                Unanswered {
                override val reason: String
                    get() = "rate limited"

                override fun toError(): WikiError.Transport = WikiError.Transport.RateLimited(retryAfter)
            }

            /**
             * An error the wiki reports in a 200 OK that goes away by itself: a read-only window, a database
             * connection that failed.
             */
            data class Transient(
                val body: JsonObject,
                override val retryAfter: Duration?,
                val code: String?,
            ) : Deferred {
                override val reason: String
                    get() = "the wiki reported $code"
            }

            data class Lag(
                val lag: Duration,
                val host: String?,
                override val retryAfter: Duration?,
            ) : Unanswered {
                override val reason: String
                    get() = "replication lag of $lag${host?.let { " on $it" }.orEmpty()}"

                override fun toError(): WikiError.Transport = WikiError.Transport.Maxlag(lag, host)
            }
        }
    }

    /** The defaults Wikimedia asks of bots. */
    public companion object {
        /** What Wikimedia asks well-behaved bots to send. */
        public const val DEFAULT_MAXLAG: Int = 5

        /**
         * Above this, a request is POSTed instead.
         *
         * MediaWiki accepts long GETs, but proxies in front of it often cap the URL length.
         */
        public const val MAX_GET_LENGTH: Int = 2000

        /**
         * The format every call asks for, whatever the action.
         *
         * Public so that a multipart upload, which cannot go through a transport, asks for the same.
         * `errorformat=plaintext` makes each warning carry a `code`, so a deprecation can be recognised
         * without reading the text.
         */
        public val DEFAULT_PARAMS: Map<String, String> =
            mapOf("format" to "json", "formatversion" to "2", "errorformat" to "plaintext")

        private const val MAXLAG_CODE = "maxlag"
        private const val RATELIMIT_CODE = "ratelimited"

        /**
         * Errors that belong to the moment rather than the request: a wiki in read-only mode during
         * maintenance, and the database failures MediaWiki reports as `internal_api_error_` plus the
         * exception class. MediaWiki rolls back the request that met one, so retrying even a write cannot
         * apply it twice. `DBQueryError` is left out, since a bad query causes it as often as a bad moment.
         */
        private val REDIRECTS = 300..399

        private val TRANSIENT_CODES =
            setOf(
                "readonly",
                "internal_api_error_DBConnectionError",
                "internal_api_error_DBQueryTimeoutError",
                "internal_api_error_DBReadOnlyError",
                "internal_api_error_DBTransactionStateError",
            )

        private val RETRYABLE_CLIENT_ERRORS = setOf(408, 425, 429)

        private val LAG_SECONDS = Regex("""([\d.]+) seconds? lagged""")
        private val LAG_HOST = Regex("""Waiting for ([^:]+):""")
    }
}

/**
 * The `origin` parameter a request from a web page at [pageOrigin] needs to reach [endpoint], or `null` when
 * it needs none.
 *
 * Outside a browser, and from a page on the wiki's own site, none: the request is not cross-site, and a page
 * on the wiki sends the reader's own session. From a page on another site, `*`, which MediaWiki answers as an
 * anonymous user to any site. Acting as an account from another site needs that site on the wiki's own
 * allow-list, which only the wiki's administrators can grant.
 */
internal fun corsOrigin(pageOrigin: String?, endpoint: ApiEndpoint): String? =
    if (pageOrigin == null || pageOrigin == endpoint.origin) null else "*"

/**
 * The parameter of [corsOrigin] as a request's URL carries it: `origin`, which MediaWiki reads from there and
 * nowhere else, or nothing when the request needs none.
 */
internal fun corsParameters(pageOrigin: String?, endpoint: ApiEndpoint): List<Pair<String, String>> {
    val origin = corsOrigin(pageOrigin, endpoint)
    return if (origin == null) emptyList() else listOf("origin" to origin)
}

/**
 * What kind of trouble a retry's [reason], as [KtorTransport] words it, was: `lag`, `rate-limit`,
 * `server-error`, `transient` for an error the wiki reports that goes away by itself, `timeout`,
 * `unreachable`, or `other` for a reason worded some other way.
 */
internal fun retryCause(reason: String): String =
    when {
        reason.startsWith("replication lag") -> "lag"
        reason == "rate limited" -> "rate-limit"
        reason.startsWith("the server answered HTTP") -> "server-error"
        reason.startsWith("the wiki reported") -> "transient"
        reason.endsWith("did not answer in time") -> "timeout"
        reason.startsWith("could not reach") -> "unreachable"
        else -> "other"
    }

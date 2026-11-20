package com.fenakhay.kwikibot.net.metrics

import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.ContentModel
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.cache.ResponseCache
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.net.transport.TransportListener
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonObject

class MetricsListenerTest {

    private val endpoint = ApiEndpoint("en.wiktionary.org")

    @Test
    fun `a transport counts its requests retries waits failures and cache hits`() = runTest {
        val metrics = Metrics()
        val attempts = mutableMapOf<String, Int>()
        val cached = ApiRequest.of("query", "titles" to "Cached")
        val cache =
            object : ResponseCache {
                override suspend fun get(request: ApiRequest): JsonObject? =
                    if (request.params["titles"] == "Cached") JsonObject(emptyMap()) else null

                override suspend fun put(request: ApiRequest, response: JsonObject) = Unit
            }
        val transport =
            transport(MetricsListener(metrics), cache) { request ->
                val title = request.url.parameters["titles"] ?: "edit"
                val attempt = attempts.getOrElse(title) { 0 } + 1
                attempts[title] = attempt
                when {
                    title == "Lagged" && attempt == 1 ->
                        json("""{"error":{"code":"maxlag","info":"Waiting for db1: 6 seconds lagged."}}""")
                    title == "Limited" && attempt == 1 ->
                        respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "3"))
                    title == "Broken" -> respond("", HttpStatusCode.ServiceUnavailable)
                    title == "Blocked" -> respond("Forbidden", HttpStatusCode.Forbidden)
                    else -> json("""{"ok":true}""")
                }
            }

        transport.call(ApiRequest.of("query", "titles" to "Lagged"))
        transport.call(ApiRequest.of("query", "titles" to "Limited"))
        assertFailsWith<WikiError.Transport.ServerError> {
            transport.call(ApiRequest.of("query", "titles" to "Broken"))
        }
        assertFailsWith<WikiError.Transport.Refused> {
            transport.call(ApiRequest.of("query", "titles" to "Blocked"))
        }
        transport.call(ApiRequest.of("edit", "title" to "Lava", kind = RequestKind.WRITE))
        transport.call(cached)

        val snapshot = metrics.snapshot()
        snapshot.value("kwikibot_requests_total", "action" to "query", "kind" to "read") shouldBe 4.0
        snapshot.value("kwikibot_requests_total", "action" to "edit", "kind" to "write") shouldBe 1.0
        snapshot.histogram("kwikibot_request_seconds")!!.count shouldBe 5
        snapshot.histogram("kwikibot_request_seconds")!!.sum shouldBe 5.0
        snapshot.value("kwikibot_retries_total", "reason" to "lag") shouldBe 1.0
        snapshot.value("kwikibot_retries_total", "reason" to "rate-limit") shouldBe 1.0
        snapshot.value("kwikibot_retries_total", "reason" to "server-error") shouldBe 1.0
        snapshot.value("kwikibot_wait_seconds_total", "why" to "lag") shouldBe 1.0
        snapshot.value("kwikibot_wait_seconds_total", "why" to "rate-limit") shouldBe 3.0
        snapshot.value("kwikibot_wait_seconds_total", "why" to "penalty") shouldBe 3.0
        snapshot.value("kwikibot_wait_seconds_total", "why" to "backoff") shouldBe 1.0
        snapshot.value("kwikibot_failures_total", "error" to "server-error") shouldBe 1.0
        snapshot.value("kwikibot_failures_total", "error" to "refused") shouldBe 1.0
        snapshot.value("kwikibot_cache_hits_total") shouldBe 1.0
    }

    @Test
    fun `each reason the transport retries for is counted under its own name`() = runTest {
        val metrics = Metrics()
        val attempts = mutableMapOf<String, Int>()
        val transport =
            transport(MetricsListener(metrics)) { request ->
                val title = request.url.parameters["titles"].orEmpty()
                val attempt = attempts.getOrElse(title) { 0 } + 1
                attempts[title] = attempt
                when {
                    attempt > 1 -> json("""{"ok":true}""")
                    title == "Slow" -> throw HttpRequestTimeoutException(endpoint.apiUrl, 1, null)
                    title == "Offline" -> throw IOException("reset")
                    else -> json("""{"error":{"code":"readonly","info":"The wiki is in read-only mode."}}""")
                }
            }

        for (title in listOf("Slow", "Offline", "ReadOnly")) {
            transport.call(ApiRequest.of("query", "titles" to title))
        }

        val snapshot = metrics.snapshot()
        snapshot.value("kwikibot_retries_total", "reason" to "timeout") shouldBe 1.0
        snapshot.value("kwikibot_retries_total", "reason" to "unreachable") shouldBe 1.0
        snapshot.value("kwikibot_retries_total", "reason" to "transient") shouldBe 1.0
        snapshot.value("kwikibot_wait_seconds_total", "why" to "backoff") shouldBe 3.0
    }

    @Test
    fun `a retry worded some other way and a relogin are counted`() {
        val metrics = Metrics()
        val listener = MetricsListener(metrics)

        listener.onRetry(ApiRequest.of("query"), 1, 2.seconds, "the moon was full")
        listener.onRelogin(Identity("Bot", 1))

        metrics.snapshot().value("kwikibot_retries_total", "reason" to "other") shouldBe 1.0
        metrics.snapshot().value("kwikibot_wait_seconds_total", "why" to "backoff") shouldBe 2.0
        metrics.snapshot().value("kwikibot_relogins_total") shouldBe 1.0
    }

    @Test
    fun `a failure is labelled with its kind of error`() {
        val metrics = Metrics()
        val listener = MetricsListener(metrics)
        val title = Title.Local(Namespace.MAIN, "Lava")
        val errors =
            mapOf(
                "timeout" to WikiError.Transport.Timeout("u"),
                "unreachable" to WikiError.Transport.Unreachable("u"),
                "server-error" to WikiError.Transport.ServerError(500, "u"),
                "refused" to WikiError.Transport.Refused(403, "u", ""),
                "rate-limited" to WikiError.Transport.RateLimited(null),
                "maxlag" to WikiError.Transport.Maxlag(1.seconds, null),
                "api" to WikiError.Api("c", "i"),
                "not-logged-in" to WikiError.Auth.NotLoggedIn("edit"),
                "login-failed" to WikiError.Auth.LoginFailed("no"),
                "no-credentials" to WikiError.Auth.NoCredentials(WikiId("w")),
                "missing-right" to WikiError.Auth.MissingRight("edit"),
                "permission-denied" to WikiError.Auth.PermissionDenied("no"),
                "account-blocked" to WikiError.Auth.AccountBlocked("no"),
                "bad-token" to WikiError.Auth.BadToken("csrf"),
                "missing-page" to WikiError.Page.Missing(title),
                "not-redirect" to WikiError.Page.NotRedirect(title),
                "unresolvable-redirect" to WikiError.Page.UnresolvableRedirect(title, "loops"),
                "bad-title" to
                    WikiError.Page.BadTitle(Title.Invalid("a[b", Title.Invalid.Reason.ILLEGAL_CHARACTER)),
                "off-wiki" to WikiError.Page.OffWiki(Title.Interwiki("w", "Lava")),
                "unsupported-content-model" to
                    WikiError.Page.UnsupportedContentModel(title, ContentModel.CSS),
                "read-only" to WikiError.ReadOnly("maintenance"),
                "unknown-site" to WikiError.Configuration.UnknownSite(LangCode("xx"), "f"),
                "missing-extension" to WikiError.Configuration.MissingExtension("Echo"),
                "version-too-old" to WikiError.Configuration.VersionTooOld("1.45", "1.39"),
                "unsupported" to WikiError.Configuration.Unsupported("parse prop", listOf("tocdata")),
            )

        errors.values.forEach { listener.onFailure(ApiRequest.of("query"), it) }

        val counted = metrics.snapshot().samples.map { it.labels.getValue("error") }
        counted.sorted() shouldBe errors.keys.sorted()
    }

    @Test
    fun `listeners joined together each hear the new calls`() {
        val heard = mutableListOf<String>()
        val recording =
            object : TransportListener {
                override fun onRequestFinished(request: ApiRequest, duration: Duration) {
                    heard += "finished ${request.action} $duration"
                }

                override fun onFailure(request: ApiRequest, error: WikiError) {
                    heard += "failed ${error.message}"
                }

                override fun onCacheHit(request: ApiRequest) {
                    heard += "cached ${request.action}"
                }
            }
        val both = TransportListener.of(recording, recording)
        val request = ApiRequest.of("query")

        both.onRequestFinished(request, 2.seconds)
        both.onFailure(request, WikiError.ReadOnly("now"))
        both.onCacheHit(request)
        TransportListener.NONE.onRequestFinished(request, 1.seconds)
        TransportListener.NONE.onFailure(request, WikiError.ReadOnly("now"))
        TransportListener.NONE.onCacheHit(request)

        heard shouldBe
            listOf(
                "finished query 2s",
                "finished query 2s",
                "failed wiki is read-only: now",
                "failed wiki is read-only: now",
                "cached query",
                "cached query",
            )
    }

    private fun TestScope.transport(
        listener: TransportListener,
        cache: ResponseCache = ResponseCache.NONE,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): KtorTransport =
        KtorTransport(
            client = HttpClient(MockEngine(handler)),
            endpoint = endpoint,
            userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
            throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
            retry = RetryPolicy(maxRetries = 1, initialDelay = 1.seconds),
            cache = cache,
            listener = listener,
        )

    private fun MockRequestHandleScope.json(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
}

package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

/** When a write is sent again, and how long a server can make the client wait. */
class KtorTransportWriteTest {

    private val endpoint = ApiEndpoint("test.example.org")
    private val userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot")
    private val edit = ApiRequest(mapOf("action" to "edit", "token" to "x+\\"), RequestKind.WRITE)

    @Test
    fun `a write whose outcome is unknown is sent once and the failure raised`() = runTest {
        val failures =
            listOf<suspend MockRequestHandleScope.() -> HttpResponseData>(
                { respondError(HttpStatusCode.BadGateway) },
                { throw IOException("connection reset") },
                { throw SocketTimeoutException("read timed out") },
            )
        for (failure in failures) {
            var calls = 0
            val transport = transport {
                calls++
                if (calls == 1) failure() else respondJson("""{"edit":{"result":"Success"}}""")
            }

            assertFailsWith<WikiError.Transport> { transport.call(edit) }
            calls shouldBe 1

            calls = 0
            transport.call(ApiRequest.of("query"))
            calls shouldBe 2
        }
    }

    @Test
    fun `a write the wiki never received or refused for now is retried`() = runTest {
        val failures =
            listOf<suspend MockRequestHandleScope.() -> HttpResponseData>(
                { throw ConnectTimeoutException("connect timed out", null) },
                { respondError(HttpStatusCode.TooManyRequests) },
                { respondJson("""{"error":{"code":"maxlag","info":"Waiting for db: 6 seconds lagged."}}""") },
            )
        for (failure in failures) {
            var calls = 0
            val transport = transport {
                calls++
                if (calls == 1) failure() else respondJson("""{"edit":{"result":"Success"}}""")
            }

            transport.call(edit)
            calls shouldBe 2
        }
    }

    @Test
    fun `a Retry-After of years is waited for ten minutes at most`() = runTest {
        var calls = 0
        val throttle =
            Throttle(read = Duration.ZERO, write = Duration.ZERO, timeSource = testScheduler.timeSource)
        val transport =
            transport(throttle = throttle, retry = RetryPolicy(maxRetries = 1)) {
                calls++
                respondError(
                    HttpStatusCode.TooManyRequests,
                    headers = headersOf(HttpHeaders.RetryAfter, "${Long.MAX_VALUE}"),
                )
            }

        assertFailsWith<WikiError.Transport.RateLimited> { transport.call(ApiRequest.of("query")) }

        calls shouldBe 2
        currentTime shouldBe 600_000
        throttle.penalize(Duration.INFINITE)
        (throttle.peek(RequestKind.READ) <= 10.minutes) shouldBe true
    }

    private fun TestScope.transport(
        throttle: Throttle =
            Throttle(read = Duration.ZERO, write = Duration.ZERO, timeSource = testScheduler.timeSource),
        retry: RetryPolicy = RetryPolicy(maxRetries = 3, initialDelay = 1.seconds),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): KtorTransport =
        KtorTransport(
            client = HttpClient(MockEngine(handler)),
            endpoint = endpoint,
            userAgent = userAgent,
            throttle = throttle,
            retry = retry,
        )

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
}

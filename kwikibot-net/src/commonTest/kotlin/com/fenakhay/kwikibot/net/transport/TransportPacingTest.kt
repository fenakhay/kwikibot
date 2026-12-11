package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** A transport spaces its requests further apart while the wiki is strained. */
class TransportPacingTest {

    private val endpoint = ApiEndpoint("en.wiktionary.org")
    private val userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot")

    private fun TestScope.transport(
        throttle: Throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): KtorTransport =
        KtorTransport(
            client = HttpClient(MockEngine(handler)),
            endpoint = endpoint,
            userAgent = userAgent,
            throttle = throttle,
            retry = RetryPolicy(maxRetries = 3, initialDelay = 1.seconds),
        )

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    @Test
    fun `a rate limit or replication lag slows the throttle and an answer that goes through eases it`() =
        runTest {
            val throttle =
                Throttle(read = Duration.ZERO, write = Duration.ZERO, timeSource = testScheduler.timeSource)
            var calls = 0
            val transport =
                transport(throttle = throttle) {
                    calls++
                    when (calls) {
                        1 -> respondError(HttpStatusCode.TooManyRequests)
                        2 ->
                            respondJson(
                                """{"error":{"code":"maxlag","info":"Waiting for db: 7 seconds lagged"}}"""
                            )
                        else -> respondJson("""{"ok":true}""")
                    }
                }

            transport.call(ApiRequest.of("query"))

            calls shouldBe 3
            throttle.slowdown shouldBe 1 + 3 * 0.9
        }
}

package com.fenakhay.kwikibot.net.transport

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
import kotlinx.coroutines.withContext

/** A write that [BeforeWrite] no longer allows is held back right before it would be sent. */
class BeforeWriteTest {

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
    fun `a write is asked about again before each attempt and a refused one never reaches the wiki`() =
        runTest {
            var sent = 0
            var asked = 0
            val transport = transport {
                sent++
                if (sent == 1) respondError(HttpStatusCode.TooManyRequests)
                else respondJson("""{"ok":true}""")
            }
            val write = ApiRequest.of("edit", "title" to "Lava", kind = RequestKind.WRITE)

            withContext(BeforeWrite { ++asked < 2 }) {
                assertFailsWith<WriteWithheld> { transport.call(write) }.request shouldBe write
                transport.call(ApiRequest.of("query"))
            }

            asked shouldBe 2
            sent shouldBe 2
        }
}

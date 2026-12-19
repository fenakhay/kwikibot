package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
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

/** What a transport makes of an answer by its status: a redirect, and a 4xx that only means not now. */
class TransportStatusTest {

    private fun TestScope.transport(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): KtorTransport =
        KtorTransport(
            client = HttpClient(MockEngine(handler)),
            endpoint = ApiEndpoint("en.wiktionary.org"),
            userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
            throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
            retry = RetryPolicy(maxRetries = 1, initialDelay = 1.seconds),
        )

    @Test
    fun `a redirect the client did not follow is a refusal that names where it led`() = runTest {
        var calls = 0
        val transport = transport {
            calls++
            respond(
                """{"batchcomplete":true}""",
                HttpStatusCode.Found,
                headersOf(HttpHeaders.Location, "http://en.wiktionary.org/w/api.php"),
            )
        }

        val error = assertFailsWith<WikiError.Transport.Refused> { transport.call(ApiRequest.of("query")) }

        error.status shouldBe 302
        error.detail shouldBe "redirect to http://en.wiktionary.org/w/api.php"
        calls shouldBe 1
    }

    @Test
    fun `a redirect that names nowhere is refused all the same`() = runTest {
        val transport = transport { respond("", HttpStatusCode.MultipleChoices) }

        val error = assertFailsWith<WikiError.Transport.Refused> { transport.call(ApiRequest.of("query")) }

        error.status shouldBe 300
        error.detail shouldBe "redirect to"
    }

    @Test
    fun `a request timeout that is no API answer only means not now and is tried again`() = runTest {
        var calls = 0
        val transport = transport {
            calls++
            respond("<html>Request Timeout</html>", HttpStatusCode.RequestTimeout)
        }

        val error =
            assertFailsWith<WikiError.Transport.ServerError> { transport.call(ApiRequest.of("query")) }

        error.status shouldBe 408
        calls shouldBe 2
    }

    @Test
    fun `the format every call asks for is there for an upload that goes round the transport to ask for`() {
        KtorTransport.DEFAULT_PARAMS shouldBe
            mapOf("format" to "json", "formatversion" to "2", "errorformat" to "plaintext")
    }
}

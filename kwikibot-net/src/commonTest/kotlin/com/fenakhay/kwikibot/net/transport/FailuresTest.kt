package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.model.WikiError
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

/** What a request that failed means, read from what was thrown or from the status that came back. */
class FailuresTest {

    private val url = "https://en.wiktionary.org/w/api.php"

    private suspend fun answer(
        status: HttpStatusCode,
        body: String = "",
        headers: Headers = headersOf(),
    ): HttpResponse = HttpClient(MockEngine { respond(body, status, headers) }).get(url)

    private suspend fun limited(retryAfter: String): HttpResponse =
        answer(HttpStatusCode.TooManyRequests, headers = headersOf(HttpHeaders.RetryAfter, retryAfter))

    @Test
    fun `a cancellation or a bug says nothing about the connection`() {
        transportFailure(url, CancellationException("stopped")).shouldBeNull()
        transportFailure(url, IllegalArgumentException("a request it cannot build")).shouldBeNull()
    }

    @Test
    fun `a connection that failed is a timeout when one caused it and unreachable otherwise`() {
        val reset = IOException("connection reset")
        val closedByTimeout = IOException("channel closed", SocketTimeoutException("read timed out"))

        val timeout = transportFailure(url, closedByTimeout).shouldBeInstanceOf<WikiError.Transport.Timeout>()
        val unreachable = transportFailure(url, reset).shouldBeInstanceOf<WikiError.Transport.Unreachable>()

        timeout.url shouldBe url
        timeout.cause shouldBe closedByTimeout
        unreachable.url shouldBe url
        unreachable.cause shouldBe reset
    }

    @Test
    fun `a status that says the request failed is read as what it means`() = runTest {
        val page = "<h1>Forbidden</h1>\n<p>bad  user agent</p>"

        statusFailure(url, answer(HttpStatusCode.OK)).shouldBeNull()
        statusFailure(url, limited("30"))
            .shouldBeInstanceOf<WikiError.Transport.RateLimited>()
            .retryAfter shouldBe 30.seconds
        statusFailure(url, answer(HttpStatusCode.BadGateway))
            .shouldBeInstanceOf<WikiError.Transport.ServerError>()
            .status shouldBe 502
        statusFailure(url, answer(HttpStatusCode.Forbidden), page)
            .shouldBeInstanceOf<WikiError.Transport.Refused>()
            .detail shouldBe "Forbidden bad user agent"
        statusFailure(url, answer(HttpStatusCode.NotFound))
            .shouldBeInstanceOf<WikiError.Transport.Refused>()
            .message shouldBe "HTTP 404 from $url"
    }

    @Test
    fun `a wait the server names in seconds is kept to and one it names any other way is not`() = runTest {
        limited(" 30 ").retryAfter() shouldBe 30.seconds
        limited("86400").retryAfter() shouldBe 10.minutes
        limited("Wed, 21 Oct 2026 07:28:00 GMT").retryAfter().shouldBeNull()
        limited("-5").retryAfter().shouldBeNull()
        answer(HttpStatusCode.TooManyRequests).retryAfter().shouldBeNull()
    }

    @Test
    fun `an answer within the limit is read whole and a longer one is refused`() = runTest {
        answer(HttpStatusCode.OK, "0123456789").boundedText(url, limit = 10) shouldBe "0123456789"

        val error =
            assertFailsWith<WikiError.Transport.Refused> {
                answer(HttpStatusCode.OK, "0123456789a").boundedText(url, limit = 10)
            }

        error.status shouldBe 200
        error.detail shouldBe "the answer is longer than 10 bytes"
    }

    @Test
    fun `an excerpt is the start of an answer and no more of it than was asked for`() = runTest {
        answer(HttpStatusCode.Forbidden, "blocked: bad user agent").excerpt(limit = 7) shouldBe "blocked"
        answer(HttpStatusCode.Forbidden, "blocked").excerpt() shouldBe "blocked"
    }
}

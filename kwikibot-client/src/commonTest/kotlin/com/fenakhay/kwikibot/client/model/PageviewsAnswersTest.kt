package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import io.kotest.assertions.throwables.shouldThrow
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
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

/** What the pageviews API answers that says less than usual, and the first day it can answer for. */
class PageviewsAnswersTest {

    private val day = Instant.parse("2024-01-01T00:00:00Z")
    private val asked = mutableListOf<HttpRequestData>()

    @Test
    fun `the first day with data is when Wikimedia began counting`() = runTest {
        val service = client { respondJson("""{"items":[]}""") }

        service.aggregate("en.wikipedia", Pageviews.FIRST_DAY, Pageviews.FIRST_DAY) shouldBe emptyList()

        Pageviews.FIRST_DAY shouldBe Instant.parse("2015-07-01T00:00:00Z")
        asked.single().url.encodedPath.endsWith("/daily/2015070100/2015070100") shouldBe true
    }

    @Test
    fun `a count that does not name its page is filed under the page asked about`() = runTest {
        val service = client {
            respondJson(
                """{"items":[{"project":"en.wikipedia","granularity":"daily","timestamp":"2024010100",
                   "access":"all-access","agent":"user","views":7}]}"""
            )
        }

        service.perArticle("en.wikipedia", "Albert Einstein", day, day).single().title shouldBe
            "Albert Einstein"
    }

    @Test
    fun `a 404 that is not JSON or says no detail is a refusal and not an empty answer`() = runTest {
        for (body in listOf("<h1>Not Found</h1>", """{"status":404}""")) {
            val service = client { respond(body, HttpStatusCode.NotFound) }

            shouldThrow<WikiError.Transport.Refused> { service.top("en.wikipedia", day) }.status shouldBe 404
        }
    }

    @Test
    fun `a refusal in JSON that gives no detail is reported by its text`() = runTest {
        val service = client { respondJson("""{"title":"Forbidden"}""", HttpStatusCode.Forbidden) }

        shouldThrow<WikiError.Transport.Refused> { service.top("en.wikipedia", day) }.detail shouldBe
            """{"title":"Forbidden"}"""
    }

    private fun client(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): Pageviews =
        Pageviews(
            HttpClient(
                MockEngine { request ->
                    asked += request
                    handler(request)
                }
            ),
            userAgent,
            RetryPolicy.NONE,
        )

    private fun MockRequestHandleScope.respondJson(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): HttpResponseData = respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
}

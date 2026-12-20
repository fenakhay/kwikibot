package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import kotlin.test.Test
import kotlin.time.Duration
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

/** A query service that cannot be reached, or cuts an answer off, and a client let go of after use. */
class SparqlConnectionTest {

    private val results = """{"head":{"vars":["item"]},"results":{"bindings":[]}}"""

    @Test
    fun `a query whose connection fails is asked again and one that never connects says nothing came`() =
        runTest {
            var attempts = 0
            val flaky = client {
                attempts++
                if (attempts == 1) throw IOException("connection refused") else respondJson(results)
            }

            flaky.select("SELECT ?item WHERE {}") shouldBe emptyList()
            attempts shouldBe 2

            val down = client { throw IOException("connection refused") }
            shouldThrow<WikiError.Api> { down.select("SELECT ?item WHERE {}") }.message shouldContain
                "answered nothing after 1 retries"
        }

    @Test
    fun `a failure that is not the connection's ends a query at once`() = runTest {
        var attempts = 0
        val broken = client {
            attempts++
            throw IllegalArgumentException("the engine broke")
        }

        shouldThrow<IllegalArgumentException> { broken.select("SELECT ?item WHERE {}") }.message shouldBe
            "the engine broke"
        shouldThrow<IllegalArgumentException> {
            broken.selectStreamed("SELECT ?item WHERE {}") { it.toList() }
        }
        attempts shouldBe 2
    }

    @Test
    fun `a streamed query whose connection fails before the answer is asked again`() = runTest {
        var attempts = 0
        val flaky = client {
            attempts++
            if (attempts == 1) throw IOException("connection refused") else respondTsv("?item\n<urn:a>")
        }

        flaky.selectStreamed("SELECT ?item WHERE {}") { it.toList() }.single().getValue("item").value shouldBe
            "urn:a"
        attempts shouldBe 2
    }

    @Test
    fun `a streamed answer cut off part way is not asked for again`() = runTest {
        var attempts = 0
        val cut = client {
            attempts++
            val body = ByteChannel().also { it.cancel(IOException("connection reset")) }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/tab-separated-values"))
        }

        shouldThrow<IOException> { cut.selectStreamed("SELECT ?item WHERE {}") { it.toList() } }
        attempts shouldBe 1
    }

    @Test
    fun `closing a client lets go of what it made and leaves the one it was given open`() = runTest {
        val http = HttpClient(MockEngine { respondJson(results) })

        SparqlClient(http, userAgent, SparqlClient.COMMONS, SparqlAuth.wcqs("token")).use { sparql ->
            sparql.select("SELECT ?item WHERE {}") shouldBe emptyList()
        }
        SparqlClient(http, userAgent).close()

        http.get("https://example.org").bodyAsText() shouldBe results
    }

    @Test
    fun `a cookie prints without its token`() {
        SparqlAuth.Cookie("wcqsOauth", "secret").toString() shouldBe
            "Cookie(name=wcqsOauth, value=[redacted])"
    }

    private fun client(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        SparqlClient(
            HttpClient(MockEngine(handler)),
            userAgent,
            SparqlClient.WIKIDATA,
            SparqlAuth.None,
            RetryPolicy(maxRetries = 1, initialDelay = Duration.ZERO),
        )

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.respondTsv(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/tab-separated-values"))
}

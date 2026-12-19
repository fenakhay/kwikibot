package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

class SparqlClientTest {

    private val results =
        """
        {"head":{"vars":["item","itemLabel"]},
         "results":{"bindings":[
           {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q7889"},
            "itemLabel":{"type":"literal","xml:lang":"en","value":"video game"}},
           {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q42"}}]}}
        """
            .trimIndent()

    @Test
    fun `rows are returned by variable name`() = runTest {
        val rows = client { respondJson(results) }.select("SELECT ?item WHERE {}")

        rows.size shouldBe 2
        rows.first().getValue("itemLabel").value shouldBe "video game"
        rows.first().getValue("itemLabel").language shouldBe "en"
    }

    @Test
    fun `an entity URI is reduced to the id every other part of the library wants`() = runTest {
        val rows = client { respondJson(results) }.select("SELECT ?item WHERE {}")

        rows.map { it.getValue("item").entityId } shouldBe listOf("Q7889", "Q42")
    }

    @Test
    fun `a literal is not mistaken for an entity`() = runTest {
        val rows = client { respondJson(results) }.select("SELECT ?item WHERE {}")

        rows.first().getValue("itemLabel").entityId.shouldBeNull()
    }

    @Test
    fun `the query is posted not put in the URL`() = runTest {
        var method = ""
        var body = ""
        val client = client { request ->
            method = request.method.value
            body = request.body.toByteArray().decodeToString()
            respondJson(results)
        }

        client.select("SELECT ?item WHERE { ?item wdt:P31 wd:Q7889 }")

        method shouldBe "POST"
        body.contains("wdt%3AP31") shouldBe true
    }

    @Test
    fun `an error page is reported as a failed query not as no results`() = runTest {
        val client = client {
            respond(
                "<html><body>MalformedQueryException: Encountered \" \"WHERE\"</body></html>",
                HttpStatusCode.BadRequest,
                headersOf(HttpHeaders.ContentType, "text/html"),
            )
        }

        val error = assertFailsWith<WikiError.Api> { client.select("SELECT nonsense") }

        error.info.contains("MalformedQueryException") shouldBe true
    }

    @Test
    fun `a token is sent as the cookie the query service reads`() = runTest {
        var cookie: String? = null
        val client =
            client(auth = SparqlAuth.wcqs("secret-token")) { request ->
                cookie = request.headers[HttpHeaders.Cookie]
                respondJson(results)
            }

        client.select("SELECT ?item WHERE {}")

        cookie shouldBe "wcqsOauth=secret-token"
    }

    @Test
    fun `a public service is asked without credentials`() = runTest {
        var cookie: String? = "set"
        val client = client { request ->
            cookie = request.headers[HttpHeaders.Cookie]
            respondJson(results)
        }

        client.select("SELECT ?item WHERE {}")

        cookie.shouldBeNull()
    }

    @Test
    fun `a busy service is asked again rather than reported as empty`() = runTest {
        var attempts = 0
        val client = client {
            attempts++
            if (attempts == 1) respond("", HttpStatusCode.TooManyRequests) else respondJson(results)
        }

        val rows = client.select("SELECT ?item WHERE {}")

        attempts shouldBe 2
        rows.size shouldBe 2
    }

    @Test
    fun `the wait the service asks for is honoured`() = runTest {
        var attempts = 0
        val client = client {
            attempts++
            if (attempts == 1) {
                respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "30"))
            } else {
                respondJson(results)
            }
        }

        client.select("SELECT ?item WHERE {}")

        currentTime shouldBe 30_000L
    }

    @Test
    fun `a server error is retried too`() = runTest {
        var attempts = 0
        val client = client {
            attempts++
            if (attempts == 1) respond("", HttpStatusCode.ServiceUnavailable) else respondJson(results)
        }

        client.select("SELECT ?item WHERE {}")

        attempts shouldBe 2
    }

    @Test
    fun `giving up says the service was busy not that the query was wrong`() = runTest {
        var attempts = 0
        val client =
            client(retry = RetryPolicy(maxRetries = 2)) {
                attempts++
                respond("", HttpStatusCode.TooManyRequests)
            }

        val error = assertFailsWith<WikiError.Api> { client.select("SELECT ?item WHERE {}") }

        attempts shouldBe 3
        error.info.contains("429") shouldBe true
    }

    @Test
    fun `entity ids are read from the variable asked for and a variable holding no entity yields none`() =
        runTest {
            val client = client { respondJson(results) }

            client.entityIds("SELECT ?item WHERE {}") shouldBe listOf("Q7889", "Q42")
            client.entityIds("SELECT ?item WHERE {}", variable = "itemLabel") shouldBe emptyList()
        }

    @Test
    fun `an answer with no results block or no bindings is a failed query`() = runTest {
        for (answer in listOf("""{"head":{"vars":[]}}""", """{"results":{}}""")) {
            assertFailsWith<WikiError.Api> { client { respondJson(answer) }.select("SELECT ?item WHERE {}") }
                .code shouldBe "sparqlfailed"
        }
    }

    @Test
    fun `a cell that is not a term is left out and a term that says nothing is empty`() = runTest {
        val rows = client {
            respondJson("""{"results":{"bindings":[{"item":"oops","label":{}},"not a row"]}}""")
        }
            .select("SELECT ?item WHERE {}")

        rows shouldBe listOf(mapOf("label" to SparqlValue(value = "", type = "")))
    }

    @Test
    fun `a wait the service names as a date rather than in seconds is not honoured`() = runTest {
        var attempts = 0
        val client = client {
            attempts++
            if (attempts == 1) {
                respond(
                    "",
                    HttpStatusCode.TooManyRequests,
                    headersOf(HttpHeaders.RetryAfter, "Wed, 21 Oct 2026 07:28:00 GMT"),
                )
            } else {
                respondJson(results)
            }
        }

        client.select("SELECT ?item WHERE {}")

        currentTime shouldBe RetryPolicy().initialDelay.inWholeMilliseconds
    }

    private fun client(
        auth: SparqlAuth = SparqlAuth.None,
        retry: RetryPolicy = RetryPolicy(),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ) = SparqlClient(HttpClient(MockEngine(handler)), userAgent, SparqlClient.WIKIDATA, auth, retry)

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
}

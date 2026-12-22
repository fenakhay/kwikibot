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

/** A write a [BeforeWrite] check refuses is held back right before it would be sent. */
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

            withContext(BeforeWrite { _, _ -> if (++asked < 2) null else "stopped" }) {
                assertFailsWith<WriteWithheld> { transport.call(write) }.request shouldBe write
                transport.call(ApiRequest.of("query"))
            }

            asked shouldBe 2
            sent shouldBe 2
        }

    @Test
    fun `a check sees the write and its wiki, and the wiki is told nothing of one it refuses`() = runTest {
        var sent = 0
        val transport = transport {
            sent++
            respondJson("""{"ok":true}""")
        }
        val write = ApiRequest.of("edit", "title" to "Lava", kind = RequestKind.WRITE)
        val seen = mutableListOf<Pair<String, String>>()

        withContext(
            BeforeWrite { request, to ->
                seen += request.action to to.server
                "${to.server} is read only here"
            }
        ) {
            transport.call(ApiRequest.of("query"))
            val refused = assertFailsWith<WriteWithheld> { transport.call(write) }
            refused.reason shouldBe "en.wiktionary.org is read only here"
            refused.message shouldBe "action=edit was not sent: en.wiktionary.org is read only here"
        }

        seen shouldBe listOf("edit" to "en.wiktionary.org")
        sent shouldBe 1
    }

    @Test
    fun `a check put beside another adds to it, and a write goes only when every one lets it`() = runTest {
        var sent = 0
        val transport = transport {
            sent++
            respondJson("""{"ok":true}""")
        }
        val write = ApiRequest.of("edit", "title" to "Lava", kind = RequestKind.WRITE)
        var outerAllows = true
        val outer = BeforeWrite { _, _ -> if (outerAllows) null else "outer" }
        val inner = BeforeWrite { _, _ -> null }

        withContext(outer) {
            withContext(inner) {
                transport.call(write)
                outerAllows = false
                assertFailsWith<WriteWithheld> { transport.call(write) }.reason shouldBe "outer"
            }
            withContext(BeforeWrite { _, _ -> "inner" }) {
                outerAllows = true
                assertFailsWith<WriteWithheld> { transport.call(write) }.reason shouldBe "inner"
            }
        }

        sent shouldBe 1
    }
}

package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

/** A listener that refuses a request before the wiki hears of it. */
class TransportRefusalTest {

    @Test
    fun `a request refused before it is sent never reaches the wiki`() = runTest {
        var asked = 0
        val refusing =
            object : TransportListener {
                override fun onSend(request: ApiRequest) {
                    check("token" !in request.params) { "read-only" }
                }
            }
        val transport =
            KtorTransport(
                client =
                    HttpClient(
                        MockEngine {
                            asked++
                            respond(
                                """{"ok":true}""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }
                    ),
                endpoint = ApiEndpoint("en.wiktionary.org"),
                userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
                throttle = Throttle.unpaced(),
                retry = RetryPolicy.NONE,
                listener = refusing,
            )

        assertFailsWith<IllegalStateException> { transport.call(ApiRequest.of("edit", "token" to "abc")) }
        transport.call(ApiRequest.of("query"))

        asked shouldBe 1
    }
}

package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/** A wiki [ReadOnlyWikis] names is read as usual, and a write to it never reaches it. */
class ReadOnlyWikisTest {

    private val userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot")

    private var sent = 0

    private fun TestScope.transport(endpoint: ApiEndpoint): KtorTransport =
        KtorTransport(
            client =
                HttpClient(
                    MockEngine {
                        sent++
                        respond(
                            """{"ok":true}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                ),
            endpoint = endpoint,
            userAgent = userAgent,
            throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
            retry = RetryPolicy.NONE,
        )

    @Test
    fun `a wiki open for reading only is read, and a write to it is refused before it is sent`() = runTest {
        val commons = transport(ApiEndpoint("commons.wikimedia.org"))
        val home = transport(ApiEndpoint("en.wiktionary.org"))
        val write = ApiRequest.of("edit", "title" to "Lava", kind = RequestKind.WRITE)
        val reading = ReadOnlyWikis().also { it.add(commons.endpoint) }

        withContext(reading) {
            commons.call(ApiRequest.of("query"))
            val refused = assertFailsWith<WriteWithheld> { commons.call(write) }
            refused.request shouldBe write
            refused.message.orEmpty() shouldContain "commons.wikimedia.org is open here for reading only"
            home.call(write)
        }

        sent shouldBe 2
        (commons.endpoint in reading) shouldBe true
        (home.endpoint in reading) shouldBe false
    }
}

package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RequestKind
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
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** How a transport keeps under the limits a wiki sets on the account, once the wiki first refuses it. */
class AccountRateLimitTest {

    @Test
    fun `a limit the wiki sets on the account is asked for once and keeps that action under it`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val asked = mutableListOf<String>()
        var limited = true
        val transport =
            transport(throttle) { request ->
                val action =
                    request.url.parameters["action"] ?: (request.body as FormDataContent).formData["action"]
                asked +=
                    if (request.url.parameters["uiprop"] == "ratelimits") "ratelimits" else action.orEmpty()
                when {
                    request.url.parameters["uiprop"] == "ratelimits" ->
                        respondJson(
                            """{"query":{"userinfo":{"ratelimits":{""" +
                                """"edit":{"user":{"hits":2,"seconds":60},""" +
                                """"newbie":{"hits":4,"seconds":60}},""" +
                                """"move":{"user":{"hits":0,"seconds":60}}}}}}"""
                        )

                    limited -> {
                        limited = false
                        respondJson(
                            """{"errors":[{"code":"ratelimited","text":"slow down","module":"main"}]}"""
                        )
                    }

                    else -> respondJson("""{"ok":true}""")
                }
            }
        val edit = ApiRequest.of("edit", "title" to "Foo", kind = RequestKind.WRITE)

        transport.call(edit)
        val first = currentTime
        transport.call(edit)
        transport.call(ApiRequest.of("wbeditentity", "id" to "Q1", kind = RequestKind.WRITE))
        val reads = currentTime
        transport.call(ApiRequest.of("query"))

        asked shouldBe listOf("edit", "ratelimits", "edit", "edit", "wbeditentity", "query")
        first shouldBe 1_000
        currentTime - first shouldBe 2 * 33_000
        currentTime shouldBe reads
        throttle.slowdown shouldBe 1.0
    }

    @Test
    fun `a limit the wiki does not list slows every request down as a 429 does`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        var lookups = 0
        val transport =
            transport(throttle, retry = RetryPolicy(maxRetries = 1, initialDelay = 1.seconds)) { request ->
                if (request.url.parameters["uiprop"] == "ratelimits") {
                    lookups++
                    respondJson("""{"query":{"userinfo":{"ratelimits":[]}}}""")
                } else {
                    respondJson(LIMITED)
                }
            }

        repeat(2) {
            assertFailsWith<WikiError.Transport.RateLimited> {
                transport.call(ApiRequest.of("move", "from" to "A", kind = RequestKind.WRITE))
            }
        }

        lookups shouldBe 1
        throttle.slowdown shouldBe 8.0
    }

    @Test
    fun `limits anybody asks the wiki for are kept to from then on`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val transport =
            transport(throttle) { request ->
                if (request.url.parameters["uiprop"] == "groups|ratelimits") {
                    respondJson(
                        """{"query":{"userinfo":{"ratelimits":{"move":{"user":{"hits":6,"seconds":60}}}}}}"""
                    )
                } else {
                    respondJson("""{"ok":true}""")
                }
            }
        val move = ApiRequest.of("move", "from" to "A", kind = RequestKind.WRITE)

        transport.call(ApiRequest.of("query", "meta" to "userinfo", "uiprop" to "groups|ratelimits"))
        transport.call(move)
        transport.call(move)

        currentTime shouldBe 11_000
        throttle.isLimited(ApiEndpoint("test.example.org"), "move") shouldBe true
    }

    @Test
    fun `a wiki that will not list the account's limits is asked once and slows every request down`() =
        runTest {
            val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
            var lookups = 0
            val once = RetryPolicy(maxRetries = 1, initialDelay = 1.seconds)
            val transport =
                transport(throttle, retry = once) { request ->
                    if (request.url.parameters["uiprop"] == "ratelimits") {
                        lookups++
                        respond("<h1>Forbidden</h1>", HttpStatusCode.Forbidden)
                    } else {
                        respondJson(LIMITED)
                    }
                }

            repeat(2) {
                assertFailsWith<WikiError.Transport.RateLimited> {
                    transport.call(ApiRequest.of("move", "from" to "A", kind = RequestKind.WRITE))
                }
            }

            lookups shouldBe 1
            throttle.slowdown shouldBe 8.0
        }

    @Test
    fun `limits being asked for when the caller is cancelled are asked for again by the next request`() =
        runTest {
            val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
            val asking = CompletableDeferred<Unit>()
            var lookups = 0
            var edits = 0
            val transport =
                transport(throttle) { request ->
                    when {
                        request.url.parameters["uiprop"] != "ratelimits" ->
                            respondJson(if (edits++ < 2) LIMITED else """{"ok":true}""")

                        lookups++ == 0 -> {
                            asking.complete(Unit)
                            awaitCancellation()
                        }

                        else ->
                            respondJson(
                                """{"query":{"userinfo":{"ratelimits":""" +
                                    """{"edit":{"user":{"hits":2,"seconds":60}}}}}}"""
                            )
                    }
                }
            val edit = ApiRequest.of("edit", "title" to "Foo", kind = RequestKind.WRITE)

            val cancelled = launch { transport.call(edit) }
            asking.await()
            cancelled.cancelAndJoin()
            transport.call(edit)

            lookups shouldBe 2
            throttle.isLimited(ApiEndpoint("test.example.org"), "edit") shouldBe true
        }

    @Test
    fun `a request refused while the limits are being asked for does not wait to hear them`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val asking = CompletableDeferred<Unit>()
        val listed = CompletableDeferred<Unit>()
        var lookups = 0
        val transport =
            transport(throttle, retry = RetryPolicy(maxRetries = 1, initialDelay = 1.seconds)) { request ->
                if (request.url.parameters["uiprop"] == "ratelimits") {
                    lookups++
                    asking.complete(Unit)
                    listed.await()
                    respondJson("""{"query":{"userinfo":{"ratelimits":[]}}}""")
                } else {
                    respondJson(LIMITED)
                }
            }
        val move = ApiRequest.of("move", "from" to "A", kind = RequestKind.WRITE)

        val first = async { assertFailsWith<WikiError.Transport.RateLimited> { transport.call(move) } }
        asking.await()
        assertFailsWith<WikiError.Transport.RateLimited> { transport.call(move) }
        listed.complete(Unit)
        first.await()

        lookups shouldBe 1
    }

    private fun transport(
        throttle: Throttle,
        retry: RetryPolicy = RetryPolicy(maxRetries = 3, initialDelay = 1.seconds),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): KtorTransport =
        KtorTransport(
            client = HttpClient(MockEngine(handler)),
            endpoint = ApiEndpoint("test.example.org"),
            userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
            throttle = throttle,
            retry = retry,
        )

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private companion object {
        const val LIMITED = """{"errors":[{"code":"ratelimited","text":"slow down","module":"main"}]}"""
    }
}

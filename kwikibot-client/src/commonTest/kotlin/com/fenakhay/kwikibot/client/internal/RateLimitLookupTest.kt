package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.testkit.MockTransport
import io.kotest.matchers.shouldBe
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

/** Asking a wiki for the account's rate limits once, whoever asks and however it answers. */
class RateLimitLookupTest {

    @Test
    fun `the limits are asked for once however often they are wanted`() = runTest {
        val transport = MockTransport { MockTransport.json("""{"query":{"userinfo":{"ratelimits":{}}}}""") }
        val lookup = RateLimitLookup(transport)

        lookup.askOnce()
        lookup.askOnce()

        val sent = transport.requests.single()
        sent.params shouldBe mapOf("action" to "query", "meta" to "userinfo", "uiprop" to "ratelimits")
        sent.cacheable shouldBe false
    }

    @Test
    fun `a caller that comes while another is asking does not wait and does not ask`() = runTest {
        val answer = CompletableDeferred<Unit>()
        val transport = MockTransport {
            answer.await()
            MockTransport.json("{}")
        }
        val lookup = RateLimitLookup(transport)

        val first = launch { lookup.askOnce() }
        runCurrent()
        lookup.askOnce()

        first.isActive shouldBe true
        transport.requests.size shouldBe 1
        answer.complete(Unit)
    }

    @Test
    fun `a wiki that fails to answer is not asked again`() = runTest {
        val transport = MockTransport { throw IOException("connection reset") }
        val lookup = RateLimitLookup(transport)

        lookup.askOnce()
        lookup.askOnce()

        transport.requests.size shouldBe 1
    }

    @Test
    fun `a lookup cancelled while asking stops there and the next caller asks again`() = runTest {
        var cancel = true
        val transport = MockTransport {
            if (cancel) throw CancellationException("stopped")
            MockTransport.json("{}")
        }
        val lookup = RateLimitLookup(transport)

        assertFailsWith<CancellationException> { lookup.askOnce() }
        cancel = false
        lookup.askOnce()

        transport.requests.size shouldBe 2
    }
}

package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.testkit.MockTransport
import io.kotest.matchers.shouldBe
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

/** Telling a right the session is known to lack from one nobody could find out about. */
class RightsTest {

    private fun answering(body: String) = MockTransport { MockTransport.json(body) }

    @Test
    fun `a right is lacking only when the wiki lists the session's rights without it`() = runTest {
        val listed = answering("""{"query":{"userinfo":{"id":1,"name":"Bot","rights":["read","edit"]}}}""")

        listed.lacksRight("delete") shouldBe true
        listed.lacksRight("edit") shouldBe false
        listed.requests.first().cacheable shouldBe false
    }

    @Test
    fun `an answer that lists no rights says nothing about what is lacking`() = runTest {
        answering("{}").lacksRight("delete") shouldBe false
        answering("""{"query":{}}""").lacksRight("delete") shouldBe false
        answering("""{"query":{"userinfo":{"id":1}}}""").lacksRight("delete") shouldBe false
    }

    @Test
    fun `a wiki that cannot be asked says nothing about what is lacking`() = runTest {
        val failing = MockTransport { throw IOException("connection reset") }
        val refusing = answering("""{"errors":[{"code":"readapidenied","text":"No.","module":"main"}]}""")

        failing.lacksRight("delete") shouldBe false
        refusing.lacksRight("delete") shouldBe false
    }

    @Test
    fun `asking for the rights stops when the caller is cancelled`() = runTest {
        val cancelled = MockTransport { throw CancellationException("stopped") }

        assertFailsWith<CancellationException> { cancelled.lacksRight("delete") }
    }
}

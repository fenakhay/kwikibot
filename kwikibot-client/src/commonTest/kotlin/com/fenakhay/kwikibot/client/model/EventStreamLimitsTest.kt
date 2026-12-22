package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

/**
 * A stream that sends more than any event holds, or answers in a way that says nothing, and what that costs.
 */
class EventStreamLimitsTest {

    private val volcano = """{"wiki":"enwiktionary","type":"edit","title":"volcano","namespace":0}"""

    @Test
    fun `a line longer than any event is passed over and the event it was in moves the position on`() =
        runTest(timeout = 5.minutes) {
            val body = "id: 1\ndata: " + "x".repeat(FOUR_MIB) + "\n\nid: 2\ndata: $volcano\n\n"

            val event = streams(body).recentChanges().take(1).toList().single()

            event.title shouldBe "volcano"
            event.offset shouldBe "2"
        }

    @Test
    fun `an event whose data runs past what one may carry is passed over whole`() =
        runTest(timeout = 5.minutes) {
            val half = "data: " + "x".repeat(FOUR_MIB / 2 + 1) + "\n"
            val body = "id: 1\n$half$half${half}data: $volcano\n\nid: 2\ndata: $volcano\n\n"

            val event = streams(body).recentChanges().take(1).toList().single()

            event.offset shouldBe "2"
        }

    @Test
    fun `a stream cut off before it said anything spends the retries`() = runTest {
        var asked = 0
        val client =
            HttpClient(
                MockEngine {
                    asked++
                    respond(
                        ByteChannel().also { it.cancel(IOException("connection reset")) },
                        HttpStatusCode.OK,
                    )
                }
            )

        shouldThrow<WikiError.Transport.Unreachable> {
            EventStreams(client, userAgent, RetryPolicy(maxRetries = 1, initialDelay = Duration.ZERO))
                .recentChanges()
                .toList()
        }
        asked shouldBe 2
    }

    @Test
    fun `an answer that is neither a success nor a failure is refused at once`() = runTest {
        var asked = 0
        val client =
            HttpClient(
                MockEngine {
                    asked++
                    respond("", HttpStatusCode.NotModified)
                }
            )

        val refusal =
            shouldThrow<WikiError.Transport.Refused> {
                EventStreams(client, userAgent, RetryPolicy(maxRetries = 1, initialDelay = Duration.ZERO))
                    .recentChanges()
                    .toList()
            }
        refusal.status shouldBe HttpStatusCode.NotModified.value
        asked shouldBe 1
    }

    private fun streams(body: String) =
        EventStreams(HttpClient(MockEngine { respond(body, HttpStatusCode.OK) }), userAgent)

    private companion object {
        const val FOUR_MIB = 4 * 1024 * 1024
    }
}

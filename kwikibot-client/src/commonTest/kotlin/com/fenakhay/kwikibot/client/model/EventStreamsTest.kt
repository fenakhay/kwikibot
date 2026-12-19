package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.writeStringUtf8
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

internal val userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot")

private const val BLANK_LINE = "\n\n"

class EventStreamsTest {

    private val stream =
        """
        :ok

        id: [{"topic":"codfw.mediawiki.recentchange","offset":42}]
        data: {"wiki":"enwiktionary","type":"edit","title":"volcano","namespace":0,
        data: "user":"Someone","comment":"typo","timestamp":1756684800,
        data: "bot":false,"minor":false,"revision":{"old":1,"new":2}}

        data: {"wiki":"enwiki","type":"new","title":"Volcano","namespace":0,"user":"Other"}
        """
            .trimIndent() + BLANK_LINE

    @Test
    fun `events are read off the stream and decoded`() = runTest {
        val events = streams(stream).recentChanges().take(2).toList()

        events.first().wiki shouldBe "enwiktionary"
        events.first().title shouldBe "volcano"
        events.first().revisionId shouldBe 2L
        events.first().previousRevisionId shouldBe 1L
        events.last().type shouldBe "new"
    }

    @Test
    fun `a multi-line payload is one event not several`() = runTest {
        streams(stream).recentChanges().take(1).toList().single().comment shouldBe "typo"
    }

    @Test
    fun `the stream offset is kept so a stopped bot can resume`() = runTest {
        val first = streams(stream).recentChanges().take(1).toList().single()

        first.offset?.contains("offset") shouldBe true
    }

    @Test
    fun `a keep-alive comment is not an event`() = runTest {
        streams(stream).recentChanges().take(2).toList().size shouldBe 2
    }

    @Test
    fun `an unreadable payload is skipped rather than ending the run`() = runTest {
        val withGarbage =
            """
            data: {not json at all

            data: {"wiki":"enwiktionary","type":"edit","title":"volcano","namespace":0}
            """
                .trimIndent() + BLANK_LINE

        val events = streams(withGarbage).recentChanges().take(1).toList()

        events.single().title shouldBe "volcano"
    }

    @Test
    fun `an event with a field of the wrong shape does not end the stream`() = runTest {
        val misshapen =
            """
            data: {"wiki":"enwiktionary","title":"volcano","meta":"none","revision":7}

            data: {"wiki":"enwiktionary","title":"mountain","revision":{"old":1,"new":2}}
            """
                .trimIndent() + BLANK_LINE

        val events = streams(misshapen).recentChanges().take(2).toList()

        events.map { it.title } shouldBe listOf("volcano", "mountain")
        events.first().revisionId.shouldBeNull()
        events.last().revisionId shouldBe 2L
    }

    @Test
    fun `an event naming no wiki is filed under its domain and one with no time takes the time sent`() =
        runTest {
            val sparse =
                """
                event: message
                data: {"title":"volcano","meta":{"domain":"en.wiktionary.org","dt":"2026-10-01T12:00:00Z"}}

                data: {"wiki":"enwiki"}

                data: {"title":"lava"}
                """
                    .trimIndent() + BLANK_LINE

            val events = streams(sparse).recentChanges().take(2).toList()

            events.map { it.title } shouldBe listOf("volcano", "lava")
            events.map { it.wiki } shouldBe listOf("en.wiktionary.org", "")
            events.map { it.timestamp } shouldBe listOf(Instant.parse("2026-10-01T12:00:00Z"), null)
            events.last().type shouldBe ""
            events.last().namespace shouldBe 0
        }

    @Test
    fun `page creations are their own stream and a stream resumes from where it was asked to`() = runTest {
        val asked = mutableListOf<Url>()
        val streams =
            EventStreams(
                HttpClient(
                    MockEngine { request ->
                        asked += request.url
                        respond(
                            stream,
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "text/event-stream"),
                        )
                    }
                ),
                userAgent,
            )

        streams.pageCreations(since = "2026-10-01T00:00:00Z").take(1).toList()
        streams.recentChanges().take(1).toList()

        asked.map { it.encodedPath } shouldBe listOf("/v2/stream/page-create", "/v2/stream/recentchange")
        asked.map { it.parameters["since"] } shouldBe listOf("2026-10-01T00:00:00Z", null)
    }

    @Test
    fun `an offset goes in the header and a closed connection resumes from the last event`() = runTest {
        val resumed = mutableListOf<String?>()
        val since = mutableListOf<String?>()
        val streams =
            EventStreams(
                HttpClient(
                    MockEngine { request ->
                        resumed += request.headers["Last-Event-ID"]
                        since += request.url.parameters["since"]
                        respond(stream, HttpStatusCode.OK)
                    }
                ),
                userAgent,
            )

        streams.recentChanges(since = "[{\"offset\":1}]").take(3).toList()

        resumed.first() shouldBe "[{\"offset\":1}]"
        resumed[1] shouldBe """[{"topic":"codfw.mediawiki.recentchange","offset":42}]"""
        since shouldBe listOf(null, null)
    }

    @Test
    fun `a cut event leaves the position at the last whole one`() = runTest {
        val cutOff =
            """
            id: [{"offset":1}]
            data: {"title":"volcano"}

            id: [{"offset":2}]
            data: {"title":"half
            """
                .trimIndent()
        val resumed = mutableListOf<String?>()
        val streams =
            EventStreams(
                HttpClient(
                    MockEngine { request ->
                        resumed += request.headers["Last-Event-ID"]
                        respond(cutOff, HttpStatusCode.OK)
                    }
                ),
                userAgent,
            )

        streams.recentChanges().take(2).toList()

        resumed shouldBe listOf(null, """[{"offset":1}]""")
    }

    @Test
    fun `an unreadable event still moves the position on`() = runTest {
        val garbled =
            """
            id: [{"offset":7}]
            data: {not json

            """
                .trimIndent() + BLANK_LINE
        val resumed = mutableListOf<String?>()
        val answers = ArrayDeque(listOf(garbled, stream))
        val streams =
            EventStreams(
                HttpClient(
                    MockEngine { request ->
                        resumed += request.headers["Last-Event-ID"]
                        respond(answers.removeFirstOrNull() ?: stream, HttpStatusCode.OK)
                    }
                ),
                userAgent,
            )

        streams.recentChanges().take(1).toList()

        resumed shouldBe listOf(null, """[{"offset":7}]""")
    }

    @Test
    fun `a server error is waited out as it asks and a recovery resets the count`() = runTest {
        val answers = ArrayDeque(listOf(HttpStatusCode.ServiceUnavailable, HttpStatusCode.TooManyRequests))
        val client =
            HttpClient(
                MockEngine {
                    val status = answers.removeFirstOrNull() ?: HttpStatusCode.OK
                    respond(
                        if (status == HttpStatusCode.OK) stream else "busy",
                        status,
                        headersOf(HttpHeaders.RetryAfter, "90"),
                    )
                }
            )

        val events = EventStreams(client, userAgent).recentChanges().take(1).toList()

        events.single().title shouldBe "volcano"
        currentTime shouldBe 91_000L
    }

    @Test
    fun `a refusal surfaces at once`() = runTest {
        var asked = 0
        val client =
            HttpClient(
                MockEngine {
                    asked++
                    respond("<p>go away</p>", HttpStatusCode.Forbidden)
                }
            )

        val refused =
            assertFailsWith<WikiError.Transport.Refused> {
                EventStreams(client, userAgent).recentChanges().toList()
            }

        refused.detail shouldBe "go away"
        asked shouldBe 1
    }

    @Test
    fun `a stream that keeps failing raises once the retries are spent`() = runTest {
        var asked = 0
        val down =
            HttpClient(
                MockEngine {
                    asked++
                    throw IOException("connection refused")
                }
            )
        val silent = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
        val broken = HttpClient(MockEngine { throw IllegalArgumentException("a bug") })
        val retry = RetryPolicy(maxRetries = 2)

        assertFailsWith<WikiError.Transport.Unreachable> {
            EventStreams(down, userAgent, retry).recentChanges().toList()
        }
        asked shouldBe 3
        assertFailsWith<WikiError.Transport.Unreachable> {
            EventStreams(silent, userAgent, retry, "https://example.org").recentChanges().toList()
        }
        assertFailsWith<IllegalArgumentException> {
            EventStreams(broken, userAgent, RetryPolicy.NONE).recentChanges().toList()
        }
    }

    /** A body that closes with [failure] once the response has begun. */
    private fun cutBy(failure: Throwable): ByteChannel = ByteChannel().also { it.cancel(failure) }

    @Test
    fun `a quiet stream closed again and again costs no retries and resumes from the last id`() = runTest {
        val quiet = ":ok" + BLANK_LINE
        val answers = ArrayDeque(listOf(stream) + List(10) { quiet })
        val resumed = mutableListOf<String?>()
        val client =
            HttpClient(
                MockEngine { request ->
                    resumed += request.headers["Last-Event-ID"]
                    respond(answers.removeFirstOrNull() ?: stream, HttpStatusCode.OK)
                }
            )

        EventStreams(client, userAgent, RetryPolicy(maxRetries = 1)).recentChanges().take(3).toList()

        resumed.size shouldBe 12
        resumed.last() shouldBe """[{"topic":"codfw.mediawiki.recentchange","offset":42}]"""
    }

    @Test
    fun `a stream that answered and then said nothing until it timed out costs no retries`() = runTest {
        var asked = 0
        val client =
            HttpClient(
                MockEngine {
                    if (++asked <= 10) {
                        respond(cutBy(SocketTimeoutException("silent", null)), HttpStatusCode.OK)
                    } else {
                        respond(stream, HttpStatusCode.OK)
                    }
                }
            )

        val events =
            EventStreams(client, userAgent, RetryPolicy(maxRetries = 1)).recentChanges().take(1).toList()

        events.single().title shouldBe "volcano"
        asked shouldBe 11
    }

    @Test
    fun `a stream the network cuts off after its keep-alives costs no retries`() = runTest {
        var asked = 0
        val client =
            HttpClient(
                MockEngine {
                    if (++asked <= 10) {
                        val body = ByteChannel(autoFlush = true)
                        CoroutineScope(Dispatchers.Default).launch {
                            body.writeStringUtf8(":ok$BLANK_LINE")
                            delay(100.milliseconds)
                            body.cancel(IOException("connection reset by peer"))
                        }
                        respond(body, HttpStatusCode.OK)
                    } else {
                        respond(stream, HttpStatusCode.OK)
                    }
                }
            )

        val events =
            EventStreams(client, userAgent, RetryPolicy(maxRetries = 1)).recentChanges().take(1).toList()

        events.single().title shouldBe "volcano"
        asked shouldBe 11
    }

    @Test
    fun `a timeout before the server answers still spends the retries`() = runTest {
        var asked = 0
        val client =
            HttpClient(
                MockEngine {
                    asked++
                    throw SocketTimeoutException("never answered", null)
                }
            )

        assertFailsWith<WikiError.Transport.Timeout> {
            EventStreams(client, userAgent, RetryPolicy(maxRetries = 2)).recentChanges().toList()
        }
        asked shouldBe 3
    }

    @Test
    fun `a connection that delivered events starts the count again`() = runTest {
        val plan = ArrayDeque(listOf(false, true, false, true, false, false))
        var asked = 0
        val client =
            HttpClient(
                MockEngine {
                    asked++
                    if (plan.removeFirst()) respond(stream, HttpStatusCode.OK)
                    else throw IOException("connection refused")
                }
            )

        assertFailsWith<WikiError.Transport.Unreachable> {
            EventStreams(client, userAgent, RetryPolicy(maxRetries = 1)).recentChanges().toList()
        }
        asked shouldBe 6
    }

    @Test
    fun `a client with a timeout does not apply it to the stream`() = runTest {
        val client = HttpClient(MockEngine { respond(stream, HttpStatusCode.OK) }) { install(HttpTimeout) }

        EventStreams(client, userAgent).recentChanges().take(1).toList().single().title shouldBe "volcano"
    }

    @Test
    fun `matching filters on wiki and namespace together`() = runTest {
        val events = streams(stream).recentChanges().take(2).toList()

        events.count { it.matches("enwiktionary") } shouldBe 1
        events.count { it.matches("enwiktionary", setOf(4)) } shouldBe 0
    }

    @Test
    fun `an event with no blank line after it is not delivered`() = runTest {
        val cutOff =
            """
            data: {"wiki":"enwiktionary","type":"edit","title":"volcano","namespace":0}

            data: {"wiki":"enwiktionary","type":"edit","title":"half
            """
                .trimIndent()

        streams(cutOff).recentChanges().take(1).toList().size shouldBe 1
    }

    private fun streams(body: String) =
        EventStreams(
            HttpClient(
                MockEngine {
                    respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                }
            ),
            userAgent,
        )
}

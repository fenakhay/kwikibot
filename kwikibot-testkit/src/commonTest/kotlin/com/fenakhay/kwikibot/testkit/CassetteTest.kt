package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.model.file.UploadOutcome
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.write
import kotlinx.io.writeString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

class CassetteTest {

    private val bot = Credentials.BotPassword("TestBot", "kwikibot", CassetteServer.PASSWORD)

    private fun file(name: String): Path = Path(temporaryDirectory("cassette"), name)

    private fun TestScope.config(maxlag: Int? = 5) =
        WikiConfig(
            userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
            throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
            retry = RetryPolicy.NONE,
            maxlag = maxlag,
        )

    /** Logs in, reads a page, edits it and reads it again, through [engine]: everything the session saw. */
    private suspend fun TestScope.session(
        engine: HttpClientEngine,
        credentials: Credentials = bot,
        maxlag: Int? = 5,
    ): List<Any?> =
        WikiClient(config(maxlag), credentials, engine).use { client ->
            val wiki = client.wiki(ApiEndpoint("test.example.org"))
            val page = wiki.ref("Volcano")
            val before = wiki.pages.content(page)?.text
            val saved =
                wiki.pages.edit(page) {
                    text = "lava"
                    summary = "testing a cassette"
                }
            val after = wiki.pages.content(page)
            listOf(wiki.identity.name, before, saved, after?.text, after?.revisionId)
        }

    private fun Path.text(): String = SystemFileSystem.source(this).buffered().use { it.readString() }

    private fun Path.write(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }

    /** A server that answers every request with [body] and the content type [type]. */
    private fun answering(body: ByteArray, type: String?): MockEngine = MockEngine {
        respond(body, HttpStatusCode.OK, type?.let { headersOf(HttpHeaders.ContentType, it) } ?: headersOf())
    }

    /** A server that answers with tokens, a password, a cookie and headers a cassette leaves out. */
    private fun tokenServer(): MockEngine = MockEngine {
        respond(
            """{"query":{"tokens":{"csrftoken":"abc+\\","patroltoken":"+\\"}},"password":"p"}""",
            HttpStatusCode.OK,
            headersOf(
                HttpHeaders.ContentType to listOf("application/json"),
                HttpHeaders.SetCookie to listOf("session=secret"),
                HttpHeaders.RetryAfter to listOf("5"),
                "X-Served-By" to listOf("mw1234"),
            ),
        )
    }

    /** Records what [ask] sends through [server], saves it, and replays the same through the file. */
    private suspend fun recordThenReplay(
        server: HttpClientEngine,
        ask: suspend (HttpClient) -> HttpResponse,
    ): Pair<HttpResponse, HttpResponse> {
        val path = file("round-trip.json")
        val recorder = Cassette.record(path, server)
        val recorded = HttpClient(recorder.engine()).use { ask(it) }
        recorder.save()
        recorder.close()
        val player = Cassette.replay(path)
        val replayed = HttpClient(player.engine()).use { ask(it) }
        player.close()
        return recorded to replayed
    }

    @Test
    fun `a session recorded against a server replays with the same results and no server`() = runTest {
        val server = CassetteServer()
        val path = file("session.json")

        val recorder = Cassette.record(path, server.engine)
        recorder.isRecording shouldBe true
        val recorded = session(recorder.engine())
        recorder.save()
        recorder.close()
        val sent = server.count()

        val player = Cassette.replay(path)
        player.isRecording shouldBe false
        player.path shouldBe path
        val replayed = session(player.engine())
        player.close()

        replayed shouldBe recorded
        recorded[1] shouldBe "ash"
        recorded[3] shouldBe "lava"
        server.count() shouldBe sent
    }

    @Test
    fun `the session cookie the server sets reaches the client while recording`() = runTest {
        val server = CassetteServer()
        val recorder = Cassette.record(file("cookie.json"), server.engine)

        session(recorder.engine())[0] shouldBe "TestBot"
        recorder.close()

        server.requests().count { it["action"] == "edit" } shouldBe 1
    }

    @Test
    fun `maxlag tokens and passwords are not compared`() = runTest {
        val path = file("volatile.json")
        val recorder = Cassette.record(path, CassetteServer().engine)
        val recorded = session(recorder.engine(), maxlag = 5)
        recorder.save()
        recorder.close()

        val player = Cassette.replay(path)
        val other = bot.copy(password = "a different password")
        session(player.engine(), credentials = other, maxlag = null) shouldBe recorded
        player.close()
    }

    @Test
    fun `a recorded login file holds neither the password nor a token nor the cookie`() = runTest {
        val path = file("login.json")
        val recorder = Cassette.record(path, CassetteServer().engine)
        session(recorder.engine())
        recorder.save()
        recorder.close()

        val text = path.text()
        text shouldNotContain CassetteServer.PASSWORD
        text shouldNotContain "logintoken-secret"
        text shouldNotContain "csrftoken-secret"
        text shouldNotContain CassetteServer.SESSION
        text shouldNotContain "lgpassword"
        text shouldNotContain "Set-Cookie"
        text shouldContain "\"logintoken\": \"[redacted]+\\\\\""
        text shouldContain "\"lgname\": \"TestBot@kwikibot\""
    }

    @Test
    fun `an anonymous session's address is written and told to the client as 192_0_2_1`() = runTest {
        val path = file("anonymous.json")
        suspend fun identity(engine: HttpClientEngine): String =
            WikiClient(config(), Credentials.Anonymous, engine).use { client ->
                client.wiki(ApiEndpoint("test.example.org")).identity.name
            }

        val recorder = Cassette.record(path, CassetteServer().engine)
        val recorded = identity(recorder.engine())
        recorder.save()
        recorder.close()
        val player = Cassette.replay(path)
        val replayed = identity(player.engine())
        player.close()

        recorded shouldBe ANONYMOUS_ADDRESS
        replayed shouldBe ANONYMOUS_ADDRESS
        path.text() shouldNotContain CassetteServer.ANONYMOUS_ADDRESS_SEEN
    }

    @Test
    fun `an address seen once is hidden in later answers and a logged in name is kept`() {
        val addresses = AnonymousAddresses()
        val json = ContentType.Application.Json
        fun disguised(text: String) = addresses.disguised(text.encodeToByteArray(), json).decodeToString()

        disguised("""{"query":{"userinfo":{"id":7,"name":"TestBot"}}}""") shouldContain "TestBot"
        disguised("""{"query":{"userinfo":{"id":0,"name":"203.0.113.7","anon":""}}}""") shouldBe
            """{"query":{"userinfo":{"id":0,"name":"192.0.2.1","anon":""}}}"""
        disguised("""{"query":{"pages":[{"revisions":[{"user":"203.0.113.7"}]}]}}""") shouldBe
            """{"query":{"pages":[{"revisions":[{"user":"192.0.2.1"}]}]}}"""
        addresses
            .disguised("203.0.113.7".encodeToByteArray(), ContentType.Text.Plain)
            .decodeToString() shouldBe "203.0.113.7"
    }

    @Test
    fun `an OAuth bearer token is not written`() = runTest {
        val path = file("oauth.json")
        val recorder = Cassette.record(path, CassetteServer().engine)
        val oauth = Credentials.OAuth2(CassetteServer.ACCESS_TOKEN)
        val recorded = session(recorder.engine(), credentials = oauth)
        recorder.save()
        recorder.close()

        path.text() shouldNotContain CassetteServer.ACCESS_TOKEN
        recorded[0] shouldBe "TestBot"
        val player = Cassette.replay(path)
        session(player.engine(), credentials = Credentials.OAuth2("another token")) shouldBe recorded
        player.close()
    }

    @Test
    fun `an upload round-trips with its file kept as a size and a hash`() = runTest {
        val directory = temporaryDirectory("cassette-upload")
        val image = Path(directory, "lava.png")
        SystemFileSystem.sink(image).buffered().use { it.write("PNG-BYTES-OF-LAVA".encodeToByteArray()) }
        val path = Path(directory, "upload.json")

        suspend fun upload(engine: HttpClientEngine): UploadOutcome =
            WikiClient(config(), bot, engine).use { client ->
                val wiki = client.wiki(ApiEndpoint("test.example.org"))
                wiki.files.upload(image, wiki.ref("File:Lava.png"), comment = "lava")
            }

        val recorder = Cassette.record(path, CassetteServer().engine)
        val recorded = upload(recorder.engine())
        recorder.save()
        recorder.close()
        val replayed = Cassette.replay(path).use { upload(it.engine()) }

        recorded.shouldBeInstanceOf<UploadOutcome.Uploaded>()
        replayed shouldBe recorded
        val text = path.text()
        text shouldNotContain "PNG-BYTES-OF-LAVA"
        text shouldContain "\"fileName\": \"lava.png\""
        text shouldContain "\"size\": 17"
        text shouldContain "\"sha256\": \"" + sha256Of("PNG-BYTES-OF-LAVA") + "\""
        text shouldContain "\"comment\": \"lava\""
    }

    @Test
    fun `an upload of other bytes is told apart by its parts`() = runTest {
        val directory = temporaryDirectory("cassette-parts")
        val image = Path(directory, "lava.png")
        val path = Path(directory, "upload.json")

        suspend fun upload(engine: HttpClientEngine, bytes: String) {
            SystemFileSystem.sink(image).buffered().use { it.write(bytes.encodeToByteArray()) }
            WikiClient(config(), bot, engine).use { client ->
                val wiki = client.wiki(ApiEndpoint("test.example.org"))
                wiki.files.upload(image, wiki.ref("File:Lava.png"))
            }
        }

        val recorder = Cassette.record(path, CassetteServer().engine)
        upload(recorder.engine(), "first")
        recorder.save()
        recorder.close()

        val missed =
            Cassette.replay(path).use { player ->
                shouldThrow<AssertionError> { upload(player.engine(), "other") }
            }
        missed.message shouldContain "[file: lava.png, 5 bytes]"
        missed.message shouldContain "differs in parts"
    }

    @Test
    fun `a cassette file is written in a fixed order that reads back`() = runTest {
        val path = file("format.json")
        val recorder = Cassette.record(path, tokenServer())
        val live =
            HttpClient(recorder.engine()).use {
                it.get(
                    "https://test.example.org/w/api.php?b=2&a=1&maxlag=5&token=xyz&origin=*&curtimestamp=1"
                )
            }
        recorder.save()
        recorder.close()

        live.headers[HttpHeaders.SetCookie] shouldBe "session=secret"
        live.bodyAsText() shouldContain "abc+\\"
        path.text() shouldBe
            """
            {
              "format": 1,
              "interactions": [
                {
                  "request": {
                    "method": "GET",
                    "url": "https://test.example.org/w/api.php",
                    "params": {
                      "a": "1",
                      "b": "2"
                    }
                  },
                  "response": {
                    "status": 200,
                    "headers": {
                      "Retry-After": "5"
                    },
                    "contentType": "application/json",
                    "json": {
                      "query": {
                        "tokens": {
                          "csrftoken": "[redacted]+\\",
                          "patroltoken": "+\\"
                        }
                      },
                      "password": "[redacted]"
                    }
                  }
                }
              ]
            }

            """
                .trimIndent()
    }

    @Test
    fun `binary text and empty bodies come back as they were`() = runTest {
        val png = byteArrayOf(-119, 80, 78, 71, 0, -1, 10)
        val cases =
            listOf(
                png to "image/png",
                byteArrayOf(-1, -2, 65) to "text/plain",
                "<p>lava</p>".encodeToByteArray() to "text/html; charset=utf-8",
                "not json".encodeToByteArray() to "application/json",
                "no type".encodeToByteArray() to null,
                ByteArray(0) to "text/plain",
            )
        for ([bytes, type] in cases) {
            val [recorded, replayed] =
                recordThenReplay(answering(bytes, type)) { it.get("https://test.example.org/file") }
            replayed.bodyAsBytes().toList() shouldBe bytes.toList()
            recorded.bodyAsBytes().toList() shouldBe bytes.toList()
            replayed.headers[HttpHeaders.ContentType] shouldBe type
        }
    }

    @Test
    fun `binary bodies are kept as base64 and text as text`() = runTest {
        val path = file("bodies.json")
        val recorder = Cassette.record(path, answering(byteArrayOf(0, -1, 2), "image/png"))
        HttpClient(recorder.engine()).use { it.get("https://test.example.org/a.png") }
        recorder.save()
        recorder.close()

        path.text() shouldContain "\"base64\": \"AP8C\""
    }

    @Test
    fun `a redirect is recorded hop by hop and followed again on replay`() = runTest {
        val server = MockEngine { request ->
            if (request.url.encodedPath == "/old") {
                respond(
                    "",
                    HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "https://test.example.org/new"),
                )
            } else {
                respond("arrived", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/plain"))
            }
        }

        val [recorded, replayed] = recordThenReplay(server) { it.get("https://test.example.org/old") }

        recorded.bodyAsText() shouldBe "arrived"
        replayed.bodyAsText() shouldBe "arrived"
        server.requestHistory.size shouldBe 2
    }

    @Test
    fun `identical requests are answered in the order they were recorded`() = runTest {
        val lock = Mutex()
        var served = 0
        val server = MockEngine {
            val count = lock.withLock { ++served }
            respond("answer $count", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/plain"))
        }
        val path = file("order.json")
        val recorder = Cassette.record(path, server)
        HttpClient(recorder.engine()).use { client ->
            repeat(2) { client.get("https://test.example.org/w/api.php?action=query") }
        }
        recorder.save()
        recorder.close()

        Cassette.replay(path).use { player ->
            HttpClient(player.engine()).use { client ->
                client.get("https://test.example.org/w/api.php?action=query").bodyAsText() shouldBe "answer 1"
                client.get("https://test.example.org/w/api.php?action=query").bodyAsText() shouldBe "answer 2"
                val spent =
                    shouldThrow<AssertionError> {
                        client.get("https://test.example.org/w/api.php?action=query")
                    }
                spent.message shouldContain "was recorded 2 time(s)"
                spent.message shouldContain "every answer to it was used"
            }
        }
    }

    @Test
    fun `a request with no recorded answer names itself and the nearest recorded one`() = runTest {
        val path = file("nearest.json")
        val recorder = Cassette.record(path, answering("{}".encodeToByteArray(), "application/json"))
        HttpClient(recorder.engine()).use { client ->
            client.get("https://test.example.org/w/api.php?action=query&titles=Lava")
            client.get("https://test.example.org/w/api.php?action=parse&page=Lava&prop=text")
        }
        recorder.save()
        recorder.close()

        Cassette.replay(path).use { player ->
            HttpClient(player.engine()).use { client ->
                val other =
                    shouldThrow<AssertionError> {
                        client.get("https://test.example.org/w/api.php?action=query&titles=Ash")
                    }
                other.message shouldContain "GET https://test.example.org/w/api.php?action=query&titles=Ash"
                other.message shouldContain "has no recorded answer in $path"
                other.message shouldContain
                    "nearest recorded request, GET https://test.example.org/w/api.php?" +
                        "action=query&titles=Lava, differs in titles"

                val posted =
                    shouldThrow<AssertionError> {
                        client.post("https://test.example.org/w/api.php?action=query&titles=Lava")
                    }
                posted.message shouldContain "differs in method"

                val elsewhere =
                    shouldThrow<AssertionError> {
                        client.get("https://other.example.org/w/api.php?action=query&titles=Lava")
                    }
                elsewhere.message shouldContain "differs in url"
            }
        }
    }

    @Test
    fun `a long value is cut short in the failure`() = runTest {
        val path = file("long.json")
        val recorder = Cassette.record(path, answering("{}".encodeToByteArray(), "application/json"))
        recorder.save()
        recorder.close()

        Cassette.replay(path).use { player ->
            HttpClient(player.engine()).use { client ->
                val missed =
                    shouldThrow<AssertionError> {
                        client.get("https://test.example.org/w/api.php?text=" + "a".repeat(100))
                    }
                missed.message shouldContain "text=" + "a".repeat(60) + "…"
                missed.message shouldContain "has no recorded answer: $path records no requests"
            }
        }
    }

    @Test
    fun `a body that is not a form is compared by its text`() = runTest {
        val path = file("json-body.json")
        val recorder =
            Cassette.record(path, answering("""{"score":1}""".encodeToByteArray(), "application/json"))
        suspend fun HttpClient.predict(revision: Int) =
            post("https://api.example.org/models/damaging:predict") {
                setBody(TextContent("""{"rev_id":$revision}""", ContentType.Application.Json))
            }
        HttpClient(recorder.engine()).use { it.predict(1) }
        recorder.save()
        recorder.close()

        path.text() shouldContain "\"body\": \"{\\\"rev_id\\\":1}\""
        Cassette.replay(path).use { player ->
            HttpClient(player.engine()).use { client ->
                client.predict(1).bodyAsText() shouldBe """{"score":1}"""
                val other = shouldThrow<AssertionError> { client.predict(2) }
                other.message shouldContain "body {\"rev_id\":2}"
                other.message shouldContain "differs in body"
            }
        }
    }

    @Test
    fun `a parameter sent twice keeps both values`() = runTest {
        val path = file("twice.json")
        val recorder = Cassette.record(path, answering("ok".encodeToByteArray(), "text/plain"))
        HttpClient(recorder.engine()).use { it.get("https://test.example.org/w/api.php?a=2&a=1&b=3") }
        recorder.save()
        recorder.close()

        path.text() shouldContain "\"a\": [\n            \"1\",\n            \"2\"\n          ]"
        Cassette.replay(path).use { player ->
            HttpClient(player.engine()).use {
                it.get("https://test.example.org/w/api.php?a=1&b=3&a=2").bodyAsText() shouldBe "ok"
            }
        }
    }

    @Test
    fun `a cassette replays when its file exists and records when it does not`() = runTest {
        val path = file("auto.json")
        val first = Cassette.auto(path, answering("ok".encodeToByteArray(), "text/plain"))
        first.isRecording shouldBe true
        HttpClient(first.engine()).use { it.get("https://test.example.org/") }
        first.save()
        first.close()

        val second = Cassette.auto(path)
        second.isRecording shouldBe false
        HttpClient(second.engine()).use { it.get("https://test.example.org/").bodyAsText() shouldBe "ok" }
        second.close()
    }

    @Test
    fun `saving a replaying cassette leaves its file as it was`() = runTest {
        val path = file("kept.json")
        path.write("""{"format":1,"interactions":[]}""")

        Cassette.replay(path).use { it.save() }

        path.text() shouldBe """{"format":1,"interactions":[]}"""
    }

    @Test
    fun `a cassette closed without saving writes nothing`() = runTest {
        val path = file("unsaved.json")
        Cassette.record(path, answering("ok".encodeToByteArray(), "text/plain")).use { cassette ->
            HttpClient(cassette.engine()).use { it.get("https://test.example.org/") }
        }

        SystemFileSystem.exists(path) shouldBe false
    }

    @Test
    fun `a file that is not a cassette is refused naming it`() {
        val path = file("not.json")
        path.write("""{"interactions":[]}""")
        shouldThrow<IllegalArgumentException> { Cassette.replay(path) }.message shouldContain
            "$path is not a cassette"

        path.write("""{"format":2,"interactions":[]}""")
        shouldThrow<IllegalArgumentException> { Cassette.replay(path) }.message shouldContain
            "it is in format 2, and this version reads format 1"
    }

    @Test
    fun `an event stream is refused while recording`() = runTest {
        val recorder = Cassette.record(file("stream.json"), answering("data: {}".encodeToByteArray(), null))
        HttpClient(recorder.engine()).use { client ->
            shouldThrow<UnsupportedOperationException> {
                    client.get("https://stream.example.org/v2/stream/recentchange") {
                        header(HttpHeaders.Accept, "text/event-stream")
                    }
                }
                .message shouldContain "cannot record the event stream"
        }
        recorder.close()
    }

    @Test
    fun `tokens and passwords are redacted however deep they are`() {
        val answer =
            Json.parseToJsonElement(
                """{"a":[{"edittoken":"x+\\","n":1,"tokens":{"csrftoken":"+\\"}},null],
                   "lgpassword":"p","counttoken":3,"name":"kept"}"""
            )

        redacted(answer).toString() shouldBe
            """{"a":[{"edittoken":"[redacted]+\\","n":1,"tokens":{"csrftoken":"+\\"}},null],""" +
                """"lgpassword":"[redacted]","counttoken":3,"name":"kept"}"""
        bytesOf("text" to JsonPrimitive("t")).decodeToString() shouldBe "t"
    }

    @Test
    fun `every parameter the library counts as a password is left out and redacted`() {
        listOf("password", "lgpassword", "retype", "oldpassword", "Retype", "sessionid").forEach {
            isIgnored(it) shouldBe true
        }

        redacted(Json.parseToJsonElement("""{"retype":"p","oldpassword":"q"}""")).toString() shouldBe
            """{"retype":"[redacted]","oldpassword":"[redacted]"}"""
    }

    private fun sha256Of(text: String): String = io.ktor.util.sha256(text.encodeToByteArray()).toHexString()
}

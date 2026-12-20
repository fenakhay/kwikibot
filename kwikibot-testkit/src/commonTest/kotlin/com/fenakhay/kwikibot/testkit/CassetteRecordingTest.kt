package com.fenakhay.kwikibot.testkit

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.random.Random
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** What a recording cassette sends on to the server, and where it writes. */
class CassetteRecordingTest {

    private fun server(): MockEngine = MockEngine {
        respond("ok", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/plain"))
    }

    @Test
    fun `a header that describes the body or that no engine may send is not passed on`() = runTest {
        val server = server()
        val recorder = Cassette.record(Path(temporaryDirectory("cassette-headers"), "headers.json"), server)

        HttpClient(recorder.engine()).use { client ->
            client.get("https://test.example.org/w/api.php") {
                header("X-Run", "7")
                header(HttpHeaders.ContentType, "text/plain")
                header("upgrade", "h2c")
            }
        }
        recorder.close()

        val sent = server.requestHistory.single().headers
        sent["X-Run"] shouldBe "7"
        sent[HttpHeaders.ContentType].shouldBeNull()
        sent[HttpHeaders.Upgrade].shouldBeNull()
    }

    @Test
    fun `a cassette named without a directory is saved where the test runs and replays from there`() =
        runTest {
            val path = Path("cassette-${Random.nextInt().toUInt()}.json")
            try {
                val recorder = Cassette.record(path, server())
                HttpClient(recorder.engine()).use { it.get("https://test.example.org/") }
                recorder.save()
                recorder.close()

                Cassette.replay(path).use { player ->
                    HttpClient(player.engine()).use {
                        it.get("https://test.example.org/").bodyAsText() shouldBe "ok"
                    }
                }
            } finally {
                SystemFileSystem.delete(path, mustExist = false)
            }
        }
}

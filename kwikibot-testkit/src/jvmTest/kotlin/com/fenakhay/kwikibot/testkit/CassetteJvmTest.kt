package com.fenakhay.kwikibot.testkit

import com.sun.net.httpserver.HttpServer
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

class CassetteJvmTest {

    @Test
    fun `a cassette given no engine records through this platform's own`(): Unit = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/w/api.php") { exchange ->
            val body = """{"batchcomplete":true}""".encodeToByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("Set-Cookie", "session=secret")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val url = "http://127.0.0.1:${server.address.port}/w/api.php?action=query"
        val path = Path(temporaryDirectory("cassette-jvm"), "nested", "own.json")

        try {
            val recorder = Cassette.record(path)
            val live = HttpClient(recorder.engine()).use { it.get(url).bodyAsText() }
            recorder.save()
            recorder.close()

            live shouldBe """{"batchcomplete":true}"""
            val text = SystemFileSystem.source(path).buffered().use { it.readString() }
            text shouldContain "\"url\": \"http://127.0.0.1:${server.address.port}/w/api.php\""
        } finally {
            server.stop(0)
        }

        Cassette.replay(path).use { player ->
            HttpClient(player.engine()).use { it.get(url).bodyAsText() } shouldBe """{"batchcomplete":true}"""
        }
    }
}

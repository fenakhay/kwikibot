package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.kotlincrypto.hash.sha2.SHA256

/**
 * A dump server for the wiki `w` serving the content exports it is given, and what the tests of a cache build
 * their releases and dumps from.
 */
class DumpServer {
    private val served = mutableMapOf<String, ByteArray>()
    private val dates = mutableSetOf<LocalDate>()

    /** The paths asked for, in order. */
    val asked = mutableListOf<String>()

    /** The server, as the cache reaches it. */
    val dumps: WikimediaDumps =
        WikimediaDumps(
            HttpClient(
                MockEngine { request ->
                    val path = request.url.encodedPath
                    asked += path
                    val body = answer(path)
                    if (body == null) respond("", HttpStatusCode.NotFound)
                    else respond(body, HttpStatusCode.OK)
                }
            ),
            UserAgent("TestBot", "1.0", "https://example.org"),
            RetryPolicy.NONE,
        )

    /**
     * A current export of `w` made on [date] of [files], each with its sum and its size unless [sized] is
     * not.
     */
    fun release(date: LocalDate, vararg files: Pair<String, ByteArray>, sized: Boolean = true): DumpRelease {
        dates += date
        files.forEach { [name, body] -> served[name] = body }
        val listed = files.map { [name, body] ->
            DumpFile(name, if (sized) body.size.toLong() else null, sha256 = sumOf(body))
        }
        return DumpRelease("w", DumpSet.Export.CURRENT, date, listed)
    }

    private fun answer(path: String): ByteArray? {
        val current = "/other/${DumpSet.Export.CURRENT.dataset}/w/"
        return when {
            path == current -> dates.joinToString("") { """<a href="$it/">x</a> """ }.encodeToByteArray()
            path.endsWith("/SHA256SUMS") ->
                served
                    .filterKeys { it.startsWith("w-${path.removePrefix(current).substringBefore('/')}") }
                    .entries
                    .joinToString("") { [name, body] -> "${sumOf(body)}  $name\n" }
                    .encodeToByteArray()
            path.endsWith("/") -> ByteArray(0)
            else -> served[path.substringAfterLast('/')]
        }
    }

    /** What [body] hashes to. */
    fun sumOf(body: ByteArray): String = SHA256().digest(body).toHexString()

    /** A dump of `w` holding one page. */
    fun dump(id: Int, title: String, text: String): ByteArray =
        ("<mediawiki><siteinfo><sitename>Test</sitename><dbname>w</dbname></siteinfo>" +
                "<page><title>$title</title><ns>0</ns><id>$id</id>" +
                "<revision><id>${id * 10}</id><text>$text</text></revision></page></mediawiki>")
            .encodeToByteArray()

    /** Writes [bytes] to [path]. */
    fun write(path: Path, bytes: ByteArray) {
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
    }
}

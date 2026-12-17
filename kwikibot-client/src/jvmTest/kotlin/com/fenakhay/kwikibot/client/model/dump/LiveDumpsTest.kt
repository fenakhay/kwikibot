package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.temporaryDirectory
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** Wikimedia's own dump server, read for its smallest wiki, iuwiktionary, a few hundred kilobytes a dump. */
@Tag("live")
class LiveDumpsTest {

    private val userAgent =
        UserAgent("kwikibot-livetest", "0.1.0", "https://en.wiktionary.org/wiki/User:FenaBot")

    private val wiki = "iuwiktionary"

    @Test
    fun `the newest content export is fetched and read and its files are served in ranges`() =
        runBlocking<Unit> {
            WikiHttpClient.create().use { http ->
                val dumps = WikimediaDumps(http, userAgent)
                val cache = DumpCache(temporaryDirectory("live-dumps"), emptyList())

                val dump = cache.fetchLatest(wiki, dumps)

                dump.isComplete shouldBe true
                dump.siteInfo().shouldNotBeNull().dbName shouldBe wiki
                dump.flow(namespaces = setOf(0)).first().namespace shouldBe 0
                cache.verify(dump) shouldBe emptyList()
                val release = dumps.release(wiki, dump.date).shouldNotBeNull()
                val partial =
                    http.get(dumps.urlOf(release, release.files.first(), primary = true)) {
                        header(HttpHeaders.Range, "bytes=0-99")
                        header(HttpHeaders.UserAgent, userAgent.headerValue)
                    }
                partial.status shouldBe HttpStatusCode.PartialContent
                partial.headers[HttpHeaders.ContentRange].orEmpty() shouldStartWith "bytes 0-99/"
                partial.headers[HttpHeaders.ETag].shouldNotBeNull()
            }
        }

    @Test
    fun `the newest articles dump is fetched and read`() =
        runBlocking<Unit> {
            WikiHttpClient.create().use { http ->
                val cache = DumpCache(temporaryDirectory("live-dumps"), emptyList())

                val dump = cache.fetchLatest(wiki, WikimediaDumps(http, userAgent), DumpSet.Legacy.ARTICLES)

                dump.siteInfo().shouldNotBeNull().dbName shouldBe wiki
                dump.flow().first().title.isNotEmpty() shouldBe true
            }
        }

    @Test
    fun `a page of the newest multistream dump is found by its title through the index`() =
        runBlocking<Unit> {
            WikiHttpClient.create().use { http ->
                val cache = DumpCache(temporaryDirectory("live-dumps"), emptyList())
                val dump =
                    cache.fetchLatest(wiki, WikimediaDumps(http, userAgent), DumpSet.Legacy.MULTISTREAM)
                val last = dump.flow().toList().last()

                val found = dump.lookup(titles = listOf(last.title)).toList()

                dump.index.shouldNotBeNull()
                found.map { it.pageId } shouldBe listOf(last.pageId)
            }
        }
}

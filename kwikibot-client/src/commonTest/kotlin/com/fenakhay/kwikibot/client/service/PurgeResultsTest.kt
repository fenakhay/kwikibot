package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.ApiPageService
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import com.fenakhay.kwikibot.testkit.MockTransport
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** What a purge says it did to each page. */
class PurgeResultsTest {

    private val wiki = WikiId("enwiktionary")

    private fun ref(text: String) = PageRef(wiki, Title.Local(Namespace.MAIN, text))

    @Test
    fun `a purge says which pages were purged left alone missing or invalid in every batch`() = runTest {
        val transport = MockTransport { request ->
            if (request.params.getValue("titles").startsWith("A")) {
                MockTransport.json(
                    """{"purge":[{"ns":0,"title":"A","purged":true},{"ns":0,"title":"B","missing":true}]}"""
                )
            } else {
                MockTransport.json(
                    """{"normalized":[{"from":"c_d","to":"C d"}],"purge":[{"ns":0,"title":"C d"},
                       {"title":"E[","invalid":true,"invalidreason":"bad"}]}"""
                )
            }
        }
        val pages =
            ApiPageService(
                transport = transport,
                tokens = TokenStore(transport),
                decoder = PageDecoder(wiki, NamespaceMap.CANONICAL),
                namespaces = NamespaceMap.CANONICAL,
                batchSize = 2,
            )

        val results = pages.purgeResults(listOf(ref("A"), ref("B"), ref("c_d"), ref("E["), ref("F")))

        results shouldBe
            mapOf(
                ref("A") to PurgeStatus.PURGED,
                ref("B") to PurgeStatus.MISSING,
                ref("c_d") to PurgeStatus.NOT_PURGED,
                ref("E[") to PurgeStatus.INVALID,
            )
        transport.requests.size shouldBe 3
    }

    @Test
    fun `a purge answer that leaves out a title or half of a renaming is read for what it does say`() =
        runTest {
            val transport = MockTransport {
                MockTransport.json(
                    """{"normalized":[{"from":"a"},{"to":"B"},{"from":"c_d","to":"C d"}],
                   "purge":[{"ns":0,"purged":true},{"ns":0,"title":"C d","purged":true}]}"""
                )
            }
            val pages =
                ApiPageService(
                    transport = transport,
                    tokens = TokenStore(transport),
                    decoder = PageDecoder(wiki, NamespaceMap.CANONICAL),
                    namespaces = NamespaceMap.CANONICAL,
                )

            pages.purgeResults(listOf(ref("a"), ref("B"), ref("c_d"))) shouldBe
                mapOf(ref("c_d") to PurgeStatus.PURGED)
        }
}

package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.ApiPageService
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import com.fenakhay.kwikibot.testkit.MockTransport
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

/** A refused edit whose page says less than was hoped about why. */
class RefusalDetailsTest {

    private val wiki = WikiId("enwiktionary")

    private val volcano = PageRef(wiki, Title.Local(Namespace.MAIN, "volcano"))

    /** A wiki refusing every edit with [code], and saying [page] of the page when asked about it. */
    private fun refusing(code: String, page: suspend () -> JsonObject): PageService {
        val transport = MockTransport { request ->
            when {
                request.params["meta"] == "tokens" ->
                    MockTransport.json("""{"query":{"tokens":{"csrftoken":"TOKEN"}}}""")
                request.params["inprop"] == "protection" -> page()
                else -> MockTransport.json("""{"errors":[{"code":"$code","text":"no","module":"edit"}]}""")
            }
        }
        return ApiPageService(
            transport = transport,
            tokens = TokenStore(transport),
            decoder = PageDecoder(wiki, NamespaceMap.CANONICAL),
            namespaces = NamespaceMap.CANONICAL,
        )
    }

    private fun page(fields: String): suspend () -> JsonObject = {
        MockTransport.json("""{"query":{"pages":[{"ns":0,"title":"volcano"$fields}]}}""")
    }

    @Test
    fun `a conflict on a page with no revision to name names none`() = runTest {
        for (fields in listOf("", ""","lastrevid":0""")) {
            refusing("editconflict", page(fields))
                .edit(volcano) { text = "new" }
                .shouldBeInstanceOf<EditOutcome.Conflict>()
                .currentRevision
                .shouldBeNull()
        }
    }

    @Test
    fun `a conflict or a protection the wiki describes no page for stays as the wiki gave it`() = runTest {
        val nothing: suspend () -> JsonObject = { MockTransport.json("""{"query":{"pages":[]}}""") }

        refusing("editconflict", nothing)
            .edit(volcano) { text = "new" }
            .shouldBeInstanceOf<EditOutcome.Conflict>()
            .currentRevision
            .shouldBeNull()
        refusing("protectedpage", nothing)
            .edit(volcano) { text = "new" }
            .shouldBeInstanceOf<EditOutcome.Protected>()
            .level
            .shouldBeNull()
    }

    @Test
    fun `a protection that names no level for editing or creating has none`() = runTest {
        val unhelpful =
            listOf(
                "",
                ""","protection":[{"type":"move","level":"sysop"}]""",
                ""","protection":[{"type":"edit"}]""",
                ""","protection":[{"type":"edit","level":""}]""",
            )

        for (fields in unhelpful) {
            refusing("protectedpage", page(fields))
                .edit(volcano) { text = "new" }
                .shouldBeInstanceOf<EditOutcome.Protected>()
                .level
                .shouldBeNull()
        }
    }

    @Test
    fun `looking into a refusal stops when the caller is cancelled`() = runTest {
        val service = refusing("protectedpage") { throw CancellationException("stopped") }

        assertFailsWith<CancellationException> { service.edit(volcano) { text = "new" } }
    }
}

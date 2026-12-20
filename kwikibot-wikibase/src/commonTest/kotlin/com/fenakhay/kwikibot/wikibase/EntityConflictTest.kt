package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.protocol.ApiFailure
import com.fenakhay.kwikibot.wikibase.entity.SiteLink
import com.fenakhay.kwikibot.wikibase.value.EntityId
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Responses in the shape Wikibase's `ApiErrorReporter::dieStatus` gives a write a uniqueness rule refused,
 * under `errorformat=plaintext`: the write's own code first, carrying every message in `data.messages`, then
 * an entry per message, coded with its key.
 */
class EntityConflictTest {

    @Test
    fun `a sitelink already on another item names that item`() {
        val conflict =
            conflictIn(
                """
                {"errors": [
                  {"code": "failed-save", "text": "Could not save the page.", "module": "wbeditentity",
                   "data": {"messages": [
                     {"name": "wikibase-api-failed-save", "parameters": []},
                     {"name": "wikibase-validator-sitelink-conflict",
                      "parameters": ["[https://en.wikipedia.org/wiki/Q5_(band) Q5 (band)]", "[[Q1345|Q1345]]"]}
                   ]}},
                  {"code": "wikibase-validator-sitelink-conflict",
                   "text": "Site link Q5 (band) is already used by item Q1345.", "module": "wbeditentity"}
                ]}
                """
            )

        conflict.shouldBeInstanceOf<SiteLinkConflict>()
        conflict.other shouldBe EntityId("Q1345")
        conflict.code shouldBe "failed-save"
        conflict.module shouldBe "wbeditentity"
        conflict.messageKey shouldBe "wikibase-validator-sitelink-conflict"
    }

    @Test
    fun `an item hidden from the account leaves the other entity unnamed`() {
        val conflict =
            conflictIn(
                """
                {"errors": [
                  {"code": "failed-save", "text": "Could not save the page."},
                  {"code": "wikibase-validator-sitelink-conflict-unknown",
                   "text": "Site link Foo is already used by another item."}
                ]}
                """
            )

        conflict.shouldBeInstanceOf<SiteLinkConflict>()
        conflict.other.shouldBeNull()
    }

    @Test
    fun `a label and description another item has are a label conflict read from the text alone`() {
        val conflict =
            conflictIn(
                """
                {"errors": [
                  {"code": "modification-failed", "text": "Item Q42 already has label \"P31\" associated with language code en, using the same description text."},
                  {"code": "wikibase-validator-label-with-description-conflict",
                   "text": "Item Q42 already has label \"Douglas\" associated with language code en."}
                ]}
                """
            )

        conflict.shouldBeInstanceOf<LabelConflict>()
        conflict.other shouldBe EntityId("Q42")
        conflict.code shouldBe "modification-failed"
    }

    @Test
    fun `a property label is named by its link even when the label looks like an id`() {
        val conflict =
            conflictIn(
                """
                {"error": {"code": "failed-save", "info": "Could not save the page.",
                  "messages": [{"name": "wikibase-validator-label-conflict",
                                "parameters": ["Q5", "en", "[[Property:P31|P31]]"]}]}}
                """
            )

        conflict.shouldBeInstanceOf<LabelConflict>()
        conflict.other shouldBe EntityId("P31")
    }

    @Test
    fun `a message with no name and an entry with no code are passed over`() {
        val conflict =
            conflictIn(
                """
                {"errors": [
                  {"code": "failed-save", "text": "Could not save the page.",
                   "data": {"messages": [
                     {"parameters": ["[[Q9|Q9]]"]},
                     {"name": "wikibase-validator-sitelink-conflict", "parameters": ["[[Q1345|Q1345]]"]}
                   ]}},
                  {"text": "Site link Foo is already used by item Q7."}
                ]}
                """
            )

        conflict.shouldBeInstanceOf<SiteLinkConflict>()
        conflict.other shouldBe EntityId("Q1345")
    }

    @Test
    fun `parameters that are not a list name no entity`() {
        val conflict =
            conflictIn(
                """
                {"error": {"code": "failed-save", "info": "Could not save the page.",
                  "messages": [{"name": "wikibase-validator-label-conflict",
                                "parameters": {"0": "[[Q5|Q5]]"}}]}}
                """
            )

        conflict.shouldBeInstanceOf<LabelConflict>()
        conflict.other.shouldBeNull()
    }

    @Test
    fun `a parameter that is not text is passed over for the ones that are`() {
        val conflict =
            conflictIn(
                """
                {"error": {"code": "failed-save", "info": "Could not save the page.",
                  "messages": [{"name": "wikibase-validator-label-conflict",
                                "parameters": [["Q1"], {"id": "Q2"}, "en", "item Q3"]}]}}
                """
            )

        conflict.shouldBeInstanceOf<LabelConflict>()
        conflict.other shouldBe EntityId("Q3")
    }

    @Test
    fun `a refusal about something else is no conflict`() {
        val response =
            json(
                """
                {"errors": [{"code": "failed-save", "text": "Could not save the page.",
                  "data": {"messages": [{"name": "wikibase-validator-malformed-value", "parameters": []}]}}]}
                """
            )

        EntityConflicts.from(response, ApiFailure.from(response)!!).shouldBeNull()
    }

    @Test
    fun `an edit refused for a conflict throws it and it is still an API error`() = runTest {
        val service =
            service(
                """
            {"errors": [
              {"code": "failed-save", "text": "Could not save the page.", "module": "wbeditentity"},
              {"code": "wikibase-validator-sitelink-conflict", "text": "Site link Foo is already used by item Q7."}
            ]}
            """
            )

        val thrown =
            assertFailsWith<WikiError.Api> {
                service.edit(EntityId("Q42")) { siteLinks = mapOf("enwiki" to SiteLink("enwiki", "Foo")) }
            }

        thrown.shouldBeInstanceOf<SiteLinkConflict>().other shouldBe EntityId("Q7")
    }

    @Test
    fun `an edit refused for anything else is a plain API error`() = runTest {
        val service = service("""{"errors": [{"code": "failed-save", "text": "Could not save the page."}]}""")

        val thrown =
            assertFailsWith<WikiError.Api> { service.edit(EntityId("Q42")) { labels = mapOf("en" to "x") } }

        (thrown is EntityConflict) shouldBe false
        thrown.code shouldBe "failed-save"
    }

    private fun conflictIn(response: String): EntityConflict {
        val body = json(response)
        return EntityConflicts.from(body, ApiFailure.from(body)!!)!!
    }

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    private fun TestScope.service(refusal: String): EntityService {
        val client =
            HttpClient(
                MockEngine { request ->
                    val body =
                        if (request.url.parameters["meta"] == "tokens")
                            """{"query":{"tokens":{"csrftoken":"T"}}}"""
                        else refusal
                    respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            )
        val transport =
            KtorTransport(
                client = client,
                endpoint = ApiEndpoint("www.wikidata.org"),
                userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
                retry = RetryPolicy.NONE,
            )
        return ApiEntityService(transport, TokenStore(transport))
    }
}

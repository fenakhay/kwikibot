package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.testkit.MockTransport
import com.fenakhay.kwikibot.wikibase.value.EntityId
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

/** A sense edit that takes glosses away and sets none. */
class SenseGlossEditTest {

    @Test
    fun `a sense edit that only removes a gloss sends the removal`() = runTest {
        val transport = MockTransport { request ->
            if (request.params["meta"] == "tokens") {
                MockTransport.json("""{"query":{"tokens":{"csrftoken":"T"}}}""")
            } else {
                MockTransport.json("""{"lastrevid":14,"success":1,"sense":{"id":"L1-S2"}}""")
            }
        }
        val service = ApiEntityService(transport, TokenStore(transport))

        val saved = service.editSense(EntityId("L1-S2"), removeGlosses = setOf("de"))

        saved.revision shouldBe 14
        saved.sense.glosses shouldBe emptyMap()
        val sent = transport.requests.single { it.action == "wbleditsenseelements" }
        Json.parseToJsonElement(sent.params.getValue("data")) shouldBe
            Json.parseToJsonElement("""{"glosses":{"de":{"language":"de","remove":""}}}""")
    }
}

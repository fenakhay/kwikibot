package com.fenakhay.kwikibot.bindings.services

import com.fenakhay.kwikibot.client.model.PageviewAccess
import com.fenakhay.kwikibot.client.model.PageviewAgent
import com.fenakhay.kwikibot.client.model.PageviewGranularity
import com.fenakhay.kwikibot.client.model.RevertRiskModel
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

/** What the Wikimedia services a binding reaches ask for unless told. */
class ServiceDefaultsTest {

    @Test
    fun `pageviews are daily from every kind of site by people unless told`() {
        granularityOf(null) shouldBe PageviewGranularity.DAILY
        accessOf(null) shouldBe PageviewAccess.ALL_ACCESS
        agentOf(null) shouldBe PageviewAgent.USER
        granularityOf(PageviewGranularity.MONTHLY) shouldBe PageviewGranularity.MONTHLY
        accessOf(PageviewAccess.entries.last()) shouldBe PageviewAccess.entries.last()
        agentOf(PageviewAgent.entries.last()) shouldBe PageviewAgent.entries.last()
    }

    @Test
    fun `liftwing is asked with the access token given`() = runTest {
        val engine = MockEngine {
            respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val liftWing = liftWingWithDefaults(HttpClient(engine), "ops@example.org", accessToken = "s3cret")

        liftWing.predict("articlequality", JsonObject(emptyMap())) shouldBe JsonObject(emptyMap())
        engine.requestHistory.single().headers[HttpHeaders.Authorization] shouldBe "Bearer s3cret"
    }

    @Test
    fun `the risk of a revert is scored by the language-agnostic model unless told`() {
        revertRiskModelOf(null) shouldBe RevertRiskModel.LANGUAGE_AGNOSTIC
        revertRiskModelOf(RevertRiskModel.entries.last()) shouldBe RevertRiskModel.entries.last()
    }
}

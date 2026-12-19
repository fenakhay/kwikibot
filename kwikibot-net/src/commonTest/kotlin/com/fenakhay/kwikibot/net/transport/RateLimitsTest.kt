package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.net.RequestKind
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** What a wiki's list of the account's limits is read as, and which requests count against which. */
class RateLimitsTest {

    private fun spacings(ratelimits: String): Map<String, Duration> =
        RateLimits.spacingsOf(
            Json.parseToJsonElement("""{"query":{"userinfo":{"ratelimits":$ratelimits}}}""").jsonObject
        )

    @Test
    fun `an answer that lists no limits sets no pace`() {
        val answers =
            listOf(
                """{}""",
                """{"query":{}}""",
                """{"query":{"userinfo":{}}}""",
                """{"query":{"userinfo":{"ratelimits":[]}}}""",
            )

        answers.forEach { RateLimits.spacingsOf(Json.parseToJsonElement(it).jsonObject) shouldBe emptyMap() }
    }

    @Test
    fun `the strictest of an action's limits sets its pace with a tenth to spare`() {
        spacings("""{"edit":{"user":{"hits":90,"seconds":60},"ip":{"hits":8,"seconds":60}}}""") shouldBe
            mapOf("edit" to 8.25.seconds)
    }

    @Test
    fun `a limit that is not one or that names no hits or no time sets no pace`() {
        spacings(
            """{"edit":5,
                "move":{"user":7},
                "upload":{"user":{"seconds":60}},
                "purge":{"user":{"hits":"many","seconds":60}},
                "delete":{"user":{"hits":3}},
                "block":{"user":{"hits":3,"seconds":"soon"}},
                "protect":{"user":{"hits":3,"seconds":0}},
                "rollback":{"user":{"hits":0,"seconds":60}}}"""
        ) shouldBe emptyMap()
    }

    @Test
    fun `a request counts against the limit MediaWiki names for its module`() {
        RateLimits.actionOf(ApiRequest.of("edit", kind = RequestKind.WRITE)) shouldBe "edit"
        RateLimits.actionOf(ApiRequest.of("wbeditentity", kind = RequestKind.WRITE)) shouldBe "edit"
        RateLimits.actionOf(ApiRequest.of("wbgetentities")) shouldBe "wbgetentities"
        RateLimits.actionOf(ApiRequest.of("thank", kind = RequestKind.WRITE)) shouldBe "thanks-notification"
        RateLimits.actionOf(ApiRequest.of("changetags", kind = RequestKind.WRITE)) shouldBe "changetag"
    }

    @Test
    fun `only a request for the account's own limits is read for them`() {
        RateLimits.asksFor(RateLimits.REQUEST) shouldBe true
        RateLimits.asksFor(
            ApiRequest.of("query", "meta" to "siteinfo|userinfo", "uiprop" to "groups|ratelimits")
        ) shouldBe true
        RateLimits.asksFor(ApiRequest.of("query", "meta" to "userinfo")) shouldBe false
        RateLimits.asksFor(ApiRequest.of("query", "uiprop" to "ratelimits")) shouldBe false
        RateLimits.asksFor(ApiRequest.of("purge", "meta" to "userinfo", "uiprop" to "ratelimits")) shouldBe
            false
    }

    @Test
    fun `limits are described in the order of their actions and none as nothing`() {
        RateLimits.describe(mapOf("move" to 8.25.seconds, "edit" to 733.milliseconds)) shouldBe
            "edit every 733ms, move every 8.25s"
        RateLimits.describe(emptyMap()) shouldBe "nothing"
    }
}

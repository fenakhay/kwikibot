package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** Answers LiftWing gives in a shape short of what a score needs, and a token sent where it should not go. */
class LiftWingShapesTest : LiftWingFixtures() {

    @Test
    fun `a token is refused for a LiftWing that is not reached over HTTPS`() {
        val refused =
            shouldThrow<IllegalArgumentException> {
                LiftWing(
                    HttpClient(engine { respondJson(damagingAnswer) }),
                    userAgent,
                    RetryPolicy.NONE,
                    "http://lw.test",
                    authorization = { "token" },
                )
            }

        refused.message shouldBe "a token goes to LiftWing only over HTTPS, and http://lw.test is not"
    }

    @Test
    fun `a revert risk with no prediction or no chance of a revert is a bad response`() = runTest {
        for (shape in
            listOf(
                """{"output":{"probabilities":{"true":0.9}}}""",
                """{"output":{"prediction":true,"probabilities":{"false":0.1}}}""",
            )) {
            shouldThrow<WikiError.Api> { client { respondJson(shape) }.revertRisk("en", einstein) }
                .code shouldBe "badresponse"
        }
    }

    @Test
    fun `a revscoring answer missing any level down to the score is a bad response`() = runTest {
        for (shape in
            listOf(
                """{"enwiki":{}}""",
                """{"enwiki":{"scores":{"1383620073":{}}}}""",
                """{"enwiki":{"scores":{"1383620073":{"damaging":{}}}}}""",
                """{"enwiki":{"scores":{"1383620073":{"damaging":{"score":""" +
                    """{"prediction":true,"probability":{"false":0.1}}}}}}}""",
            )) {
            shouldThrow<WikiError.Api> { client { respondJson(shape) }.damaging("enwiki", einstein) }
                .code shouldBe "badresponse"
        }
    }

    @Test
    fun `a quality score keeps the classes given a number and no version for a model not listed`() = runTest {
        val answers =
            listOf(
                """{"enwiki":{"models":{"damaging":{"version":"0.5.1"}},"scores":{"1383620073":
                       {"articlequality":{"score":{"prediction":"B"}}}}}}""",
                """{"enwiki":{"scores":{"1383620073":{"articlequality":{"score":
                       {"prediction":"B","probability":{"B":0.5,"C":{"value":0.3},"D":[0.2]}}}}}}}""",
            )

        val scores = answers.map { answer ->
            client { respondJson(answer) }.articleQuality("enwiki", einstein)
        }

        scores.map { it.scoreOrNull()?.probabilities } shouldBe listOf(emptyMap(), mapOf("B" to 0.5))
        scores.first().scoreOrNull()?.modelVersion shouldBe ""
    }
}

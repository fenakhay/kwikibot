package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.wikibase.value.EntityId
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/**
 * Checks the constraints of a real item on Wikidata, which only reads.
 *
 * WikibaseQualityConstraints is not in the wiki the other live tests write to, so the shape the check decodes
 * is proved here, on an item with hundreds of statements that has long had some of them breaking a
 * constraint.
 */
@Tag("live")
class LiveConstraintsTest {

    private val config =
        WikiConfig(
            userAgent = UserAgent("kwikibot-dev-check", "0.1.0", "https://github.com/fenakhay/kwikibot"),
            throttle = Throttle(read = 500.milliseconds),
        )

    @Test
    fun `Douglas Adams still has statements that break a constraint, and each reads whole`(): Unit =
        runBlocking {
            WikiClient(config).use { client ->
                val repository = client.wiki(ApiEndpoint("www.wikidata.org")).wikibase()
                val adams = EntityId("Q42")

                val results = repository.checkConstraints(listOf(adams, EntityId("Q999999999")))

                results[EntityId("Q999999999")] shouldBe emptyList()
                val found = results.getValue(adams)
                found.shouldNotBeEmpty()
                found.map { it.status }.toSet().all { it in ConstraintStatus.DEFAULT } shouldBe true
                for (result in found) {
                    result.statementId.startsWith("Q42$") shouldBe true
                    result.property.kind shouldBe EntityId.Kind.PROPERTY
                    result.snakProperty.kind shouldBe EntityId.Kind.PROPERTY
                    result.constraint.type.kind shouldBe EntityId.Kind.ITEM
                    result.constraint.id.startsWith("${result.snakProperty.value}$") shouldBe true
                    result.message.isNullOrBlank() shouldBe false
                    listOf("<span", "</a>", "&quot;", "&#039;").none {
                        it in result.message.orEmpty()
                    } shouldBe true
                    if (result.place == ConstraintPlace.MAIN) result.snakProperty shouldBe result.property
                }

                val statement = found.first().statementId
                val again = repository.checkStatementConstraints(listOf(statement), ConstraintStatus.DEFAULT)
                again.keys shouldBe setOf(statement)
                again.getValue(statement).toSet() shouldBe
                    found.filter { it.statementId == statement }.toSet()
            }
        }
}

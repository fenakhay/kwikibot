package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.wikibase.entity.Entity
import com.fenakhay.kwikibot.wikibase.value.EntityId
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/**
 * Reads a real lexeme from Wikidata, which this library can only check its lexeme writes against by reading.
 *
 * WikibaseLexeme is not in the wiki the other live tests write to, so the shapes the writes decode are proved
 * here on the one place they come from: a form or a sense in a write's answer is what a lexeme lists.
 */
@Tag("live")
class LiveLexemeTest {

    private val config =
        WikiConfig(
            userAgent = UserAgent("kwikibot-dev-check", "0.1.0", "https://github.com/fenakhay/kwikibot"),
            throttle = Throttle(read = 500.milliseconds),
        )

    @Test
    fun `the first lexeme on Wikidata still decodes with its forms senses and their statements`(): Unit =
        runBlocking {
            WikiClient(config).use { client ->
                val wikidata = client.wiki(ApiEndpoint("www.wikidata.org"))
                val lexeme = wikidata.wikibase().entity(EntityId("L1")).shouldBeInstanceOf<Entity.Lexeme>()

                lexeme.lemmas.keys.shouldNotBeEmpty()
                lexeme.language?.kind shouldBe EntityId.Kind.ITEM
                lexeme.lexicalCategory?.kind shouldBe EntityId.Kind.ITEM
                lexeme.forms.shouldNotBeEmpty()
                lexeme.senses.shouldNotBeEmpty()
                lexeme.forms.map { it.id.kind }.toSet() shouldBe setOf(EntityId.Kind.FORM)
                lexeme.senses.map { it.id.kind }.toSet() shouldBe setOf(EntityId.Kind.SENSE)
                lexeme.forms.all { it.representations.isNotEmpty() } shouldBe true

                val partStatements =
                    (lexeme.forms.flatMap { it.statements.values.flatten() } +
                        lexeme.senses.flatMap { it.statements.values.flatten() })
                partStatements.shouldNotBeEmpty()
                for (statement in partStatements) {
                    val owner = statement.id.orEmpty().substringBefore('$')
                    (EntityId(owner).kind in setOf(EntityId.Kind.FORM, EntityId.Kind.SENSE)) shouldBe true
                    EntityDecoder.decodeStatement(EntityEncoder.encodeStatement(statement)) shouldBe statement
                }
            }
        }
}

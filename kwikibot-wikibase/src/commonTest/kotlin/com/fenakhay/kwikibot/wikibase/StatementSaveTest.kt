package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.testkit.MockTransport
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Snak
import com.fenakhay.kwikibot.wikibase.value.Statement
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** A statement saved for the revision the write made, when the repository does not say which that is. */
class StatementSaveTest {

    private val adams = EntityId("Q42")
    private val childless = Statement(Snak.NoValue(EntityId("P40")))
    private val claim = """"claim":{"mainsnak":{"snaktype":"novalue","property":"P40"}}"""

    @Test
    fun `a statement write answered without the revision it made is an error`() = runTest {
        for (answer in listOf("""{$claim,"success":1}""", """{"pageinfo":{},$claim,"success":1}""")) {
            val error = shouldThrow<WikiError.Api> { repository(answer).saveStatement(adams, childless) }

            error.code shouldBe "norevision"
            error.info shouldBe "wbsetclaim named no revision for Q42"
            error.module shouldBe "wbsetclaim"
        }
    }

    @Test
    fun `an entity service of anyone else's cannot save a statement unless it says how`() = runTest {
        val api = repository("""{"pageinfo":{"lastrevid":777},$claim,"success":1}""")
        val service =
            object : EntityService by api {
                override suspend fun saveStatement(
                    target: EntityId,
                    statement: Statement,
                    summary: String,
                    baseRevision: Long?,
                ): SavedStatement =
                    super<EntityService>.saveStatement(target, statement, summary, baseRevision)
            }

        api.saveStatement(adams, childless).revision shouldBe 777
        shouldThrow<UnsupportedOperationException> { service.saveStatement(adams, childless) }
            .message shouldBe "this EntityService does not save statements"
    }

    /** A repository answering every write with [answer]. */
    private fun repository(answer: String): EntityService {
        val transport = MockTransport { request ->
            if (request.params["meta"] == "tokens") {
                MockTransport.json("""{"query":{"tokens":{"csrftoken":"T"}}}""")
            } else {
                MockTransport.json(answer)
            }
        }
        return ApiEntityService(transport, TokenStore(transport))
    }
}

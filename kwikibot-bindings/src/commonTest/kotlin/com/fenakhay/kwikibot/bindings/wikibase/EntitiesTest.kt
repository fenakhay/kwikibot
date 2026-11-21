package com.fenakhay.kwikibot.bindings.wikibase

import com.fenakhay.kwikibot.bindings.Calls
import com.fenakhay.kwikibot.bindings.openWiki
import com.fenakhay.kwikibot.wikibase.ConstraintStatus
import com.fenakhay.kwikibot.wikibase.EntityService
import com.fenakhay.kwikibot.wikibase.SavedForm
import com.fenakhay.kwikibot.wikibase.SavedSense
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Statement
import com.fenakhay.kwikibot.wikibase.wikibase
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** The Wikibase operations with defaults: what each sends with nothing given, and with everything given. */
class EntitiesTest {

    private class Recording(base: EntityService, val calls: Calls) : EntityService by base {
        override suspend fun mergeItems(
            from: EntityId,
            into: EntityId,
            ignoreConflicts: Set<String>,
            summary: String,
        ) {
            calls.record("mergeItems", from, into, ignoreConflicts, summary)
        }

        override suspend fun addForm(
            lexeme: EntityId,
            representations: Map<String, String>,
            grammaticalFeatures: List<EntityId>,
            statements: Map<EntityId, List<Statement>>,
            baseRevision: Long?,
        ): SavedForm {
            calls.record("addForm", lexeme, representations, grammaticalFeatures, statements, baseRevision)
            throw Heard
        }

        override suspend fun editForm(
            form: EntityId,
            representations: Map<String, String>,
            grammaticalFeatures: List<EntityId>?,
            removeRepresentations: Set<String>,
            baseRevision: Long?,
        ): SavedForm {
            calls.record(
                "editForm",
                form,
                representations,
                grammaticalFeatures,
                removeRepresentations,
                baseRevision,
            )
            throw Heard
        }

        override suspend fun addSense(
            lexeme: EntityId,
            glosses: Map<String, String>,
            statements: Map<EntityId, List<Statement>>,
            baseRevision: Long?,
        ): SavedSense {
            calls.record("addSense", lexeme, glosses, statements, baseRevision)
            throw Heard
        }

        override suspend fun editSense(
            sense: EntityId,
            glosses: Map<String, String>,
            removeGlosses: Set<String>,
            baseRevision: Long?,
        ): SavedSense {
            calls.record("editSense", sense, glosses, removeGlosses, baseRevision)
            throw Heard
        }
    }

    private object Heard : RuntimeException("recorded")

    @Test
    fun `constraints are checked for the usual statuses unless told`() {
        constraintStatusesOf(null) shouldBe ConstraintStatus.DEFAULT
        constraintStatusesOf(listOf(ConstraintStatus.WARNING)) shouldBe setOf(ConstraintStatus.WARNING)
    }

    @Test
    fun `each operation sends npm's defaults or what it was given`() = runTest {
        val calls = Calls()
        val entities = Recording(openWiki().wikibase(), calls)
        val q1 = EntityId("Q1")
        val q2 = EntityId("Q2")
        val lexeme = EntityId("L1")
        val form = EntityId("L1-F1")
        val sense = EntityId("L1-S1")
        val noun = EntityId("Q1084")
        val statements = mapOf(EntityId("P31") to emptyList<Statement>())
        val cases: List<Pair<suspend () -> Any?, List<Any?>>> =
            listOf(
                suspend { entities.mergeItemsWithDefaults("Q1", "Q2") } to
                    listOf("mergeItems", q1, q2, emptySet<String>(), ""),
                suspend { entities.mergeItemsWithDefaults("Q1", "Q2", listOf("sitelink"), "s") } to
                    listOf("mergeItems", q1, q2, setOf("sitelink"), "s"),
                suspend { entities.addFormWithDefaults("L1", mapOf("en" to "a")) } to
                    listOf(
                        "addForm",
                        lexeme,
                        mapOf("en" to "a"),
                        emptyList<EntityId>(),
                        emptyMap<EntityId, List<Statement>>(),
                        null,
                    ),
                suspend {
                    entities.addFormWithDefaults("L1", mapOf("en" to "a"), listOf("Q1084"), statements, 4)
                } to listOf("addForm", lexeme, mapOf("en" to "a"), listOf(noun), statements, 4L),
                suspend { entities.editFormWithDefaults("L1-F1") } to
                    listOf("editForm", form, emptyMap<String, String>(), null, emptySet<String>(), null),
                suspend {
                    entities.editFormWithDefaults(
                        "L1-F1",
                        mapOf("en" to "b"),
                        listOf("Q1084"),
                        listOf("fr"),
                        4,
                    )
                } to listOf("editForm", form, mapOf("en" to "b"), listOf(noun), setOf("fr"), 4L),
                suspend { entities.addSenseWithDefaults("L1", mapOf("en" to "g")) } to
                    listOf(
                        "addSense",
                        lexeme,
                        mapOf("en" to "g"),
                        emptyMap<EntityId, List<Statement>>(),
                        null,
                    ),
                suspend { entities.addSenseWithDefaults("L1", mapOf("en" to "g"), statements, 4) } to
                    listOf("addSense", lexeme, mapOf("en" to "g"), statements, 4L),
                suspend { entities.editSenseWithDefaults("L1-S1") } to
                    listOf("editSense", sense, emptyMap<String, String>(), emptySet<String>(), null),
                suspend { entities.editSenseWithDefaults("L1-S1", mapOf("en" to "h"), listOf("fr"), 4) } to
                    listOf("editSense", sense, mapOf("en" to "h"), setOf("fr"), 4L),
            )
        cases.forEach { [call, expected] ->
            calls.clear()
            val _ = runCatching { call() }
            calls.only shouldBe expected
        }
    }
}

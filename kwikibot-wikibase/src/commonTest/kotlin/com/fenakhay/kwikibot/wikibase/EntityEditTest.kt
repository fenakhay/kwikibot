package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.entity.SiteLink
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Snak
import com.fenakhay.kwikibot.wikibase.value.Statement
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class EntityEditTest {

    @Test
    fun `labels descriptions and sitelinks are removed one at a time beside what is set`() {
        val data =
            EntityEdit()
                .apply {
                    labels = mapOf("en" to "Douglas Adams")
                    removeLabels = setOf("fr")
                    removeDescriptions = setOf("de")
                    siteLinks = mapOf("enwiki" to SiteLink("enwiki", "Douglas Adams"))
                    removeSiteLinks = setOf("dewiki")
                }
                .data()

        data shouldBe
            json(
                """
                {
                  "labels": {
                    "en": {"language": "en", "value": "Douglas Adams"},
                    "fr": {"language": "fr", "remove": ""}
                  },
                  "descriptions": {"de": {"language": "de", "remove": ""}},
                  "sitelinks": {
                    "enwiki": {"site": "enwiki", "title": "Douglas Adams", "badges": []},
                    "dewiki": {"site": "dewiki", "remove": ""}
                  }
                }
                """
            )
    }

    @Test
    fun `statements to remove go by id in one flat list with those to set`() {
        val added = Statement(Snak.NoValue(EntityId("P40")))
        val data =
            EntityEdit()
                .apply {
                    statements = mapOf(EntityId("P40") to listOf(added))
                    removeStatements = setOf("Q42\$abc")
                }
                .data()

        data shouldBe
            json(
                $$"""
                {
                  "claims": [
                    $${EntityEncoder.encodeStatement(added)},
                    {"id": "Q42$abc", "remove": ""}
                  ]
                }
                """
            )
    }

    @Test
    fun `statements with none to remove stay grouped by property`() {
        val added = Statement(Snak.NoValue(EntityId("P40")))
        val data = EntityEdit().apply { statements = mapOf(EntityId("P40") to listOf(added)) }.data()

        data shouldBe
            json("""{"claims": ${EntityEncoder.encodeStatements(mapOf(EntityId("P40") to listOf(added)))}}""")
    }

    @Test
    fun `aliases are added and removed one at a time and an empty list empties a language`() {
        val data =
            EntityEdit()
                .apply {
                    aliases = mapOf("de" to emptyList())
                    addAliases = mapOf("en" to listOf("DNA"))
                    removeAliases = mapOf("en" to listOf("Douglas N. Adams"), "fr" to listOf("DA"))
                }
                .data()

        data shouldBe
            json(
                """
                {
                  "aliases": {
                    "de": [],
                    "en": [
                      {"language": "en", "value": "DNA", "add": ""},
                      {"language": "en", "value": "Douglas N. Adams", "remove": ""}
                    ],
                    "fr": [{"language": "fr", "value": "DA", "remove": ""}]
                  }
                }
                """
            )
    }

    @Test
    fun `a sitelink is removed with none set beside it`() {
        val edit = EntityEdit().apply { removeSiteLinks = setOf("dewiki") }

        edit.requireFits(EntityId.Kind.ITEM, creating = false)
        edit.data() shouldBe json("""{"sitelinks": {"dewiki": {"site": "dewiki", "remove": ""}}}""")
    }

    @Test
    fun `aliases are added with none set or removed and removed with none set or added`() {
        val added = EntityEdit().apply { addAliases = mapOf("en" to listOf("DNA")) }
        val removed = EntityEdit().apply { removeAliases = mapOf("en" to listOf("DNA")) }

        added.requireFits(EntityId.Kind.ITEM, creating = false)
        added.data() shouldBe json("""{"aliases": {"en": [{"language": "en", "value": "DNA", "add": ""}]}}""")
        removed.requireFits(EntityId.Kind.ITEM, creating = false)
        removed.data() shouldBe
            json("""{"aliases": {"en": [{"language": "en", "value": "DNA", "remove": ""}]}}""")
    }

    @Test
    fun `one alias may be added in a language another is removed from`() {
        val edit =
            EntityEdit().apply {
                addAliases = mapOf("en" to listOf("DNA"))
                removeAliases = mapOf("en" to listOf("Douglas N. Adams"))
            }

        edit.requireFits(EntityId.Kind.ITEM, creating = false)
        edit.data() shouldBe
            json(
                """
                {"aliases": {"en": [
                  {"language": "en", "value": "DNA", "add": ""},
                  {"language": "en", "value": "Douglas N. Adams", "remove": ""}
                ]}}
                """
            )
    }

    @Test
    fun `a lexeme's lemma is removed by its language`() {
        val edit = EntityEdit().apply { removeLemmas = setOf("en-gb") }

        edit.requireFits(EntityId.Kind.LEXEME, creating = false)
        edit.data() shouldBe json("""{"lemmas": {"en-gb": {"language": "en-gb", "remove": ""}}}""")
    }

    @Test
    fun `a removal that contradicts the rest of the edit is refused before anything is sent`() {
        refused {
            labels = mapOf("en" to "x")
            removeLabels = setOf("en")
        } shouldContain "label"
        refused {
                siteLinks = mapOf("enwiki" to SiteLink("enwiki", "X"))
                removeSiteLinks = setOf("enwiki")
            }
            .shouldContain("sitelink")
        refused {
            statements =
                mapOf(EntityId("P40") to listOf(Statement(Snak.NoValue(EntityId("P40")), id = "Q1\$a")))
            removeStatements = setOf("Q1\$a")
        } shouldContain "statement"
        refused {
            aliases = mapOf("en" to listOf("A"))
            addAliases = mapOf("en" to listOf("B"))
        } shouldContain "replace a language whole"
        refused {
            addAliases = mapOf("en" to listOf("A"))
            removeAliases = mapOf("en" to listOf("A"))
        } shouldContain "both added and removed"
        refused {
            clear = true
            removeDescriptions = setOf("en")
        } shouldContain "clear"
        refused(creating = true) { removeLabels = setOf("en") } shouldContain
            "a new entity has nothing to remove"
        refused { removeLemmas = setOf("en") } shouldContain "only a lexeme"
    }

    private fun refused(creating: Boolean = false, block: EntityEdit.() -> Unit): String =
        assertFailsWith<IllegalArgumentException> {
                EntityEdit().apply(block).requireFits(EntityId.Kind.ITEM, creating)
            }
            .message
            .orEmpty()

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject
}

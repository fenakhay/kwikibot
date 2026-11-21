import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.await
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class EntityServiceTest {

    private val mock = MockWiki()

    private fun runWiki(block: suspend TestScope.(EntityService) -> Unit) = runTest {
        val wiki = mock.open(BotPassword("Bot", "task", "secret"))
        block(wiki.entities)
        wiki.close()
    }

    private val saved =
        """{"entity":{"type":"item","id":"Q7","lastrevid":12,
        "labels":{"en":{"language":"en","value":"Lava"}}},"success":1}"""

    private val savedClaim =
        """{"claim":{"mainsnak":{"snaktype":"novalue","property":"P9"},
        "type":"statement","id":"Q7${'$'}9","rank":"normal"},"success":1}"""

    private fun last(action: String) = mock.requests.last { it["action"] == action }

    @Test
    fun `entities are read one or many at a time, by id`() = runWiki { entities ->
        entities.entity("Q42").await()?.id shouldBe "Q42"
        last("wbgetentities")["ids"] shouldBe "Q42"

        val found = entities.entities(arrayOf("Q42", "Q43")).await()
        last("wbgetentities")["ids"] shouldBe "Q42|Q43"
        found.toMap().keys shouldBe setOf("Q42")
        found.toMap().getValue("Q42").label("en") shouldBe "Douglas Adams"
    }

    @Test
    fun `the entities about pages come with the titles asked for`() = runWiki { entities ->
        mock.canned["wbgetentities"] =
            """{"entities":{"Q42":{"type":"item","id":"Q42",
              "sitelinks":{"enwiki":{"site":"enwiki","title":"Douglas Adams","badges":["Q1"]}}}}}"""

        val found = entities.forPages("enwiki", arrayOf("Douglas Adams", "Nobody")).await().single()

        last("wbgetentities")["sites"] shouldBe "enwiki"
        last("wbgetentities")["titles"] shouldBe "Douglas Adams|Nobody"
        found.title shouldBe "Douglas Adams"
        val link = found.entity.siteLink("enwiki") ?: error("no link")
        listOf(link.site, link.title) shouldBe listOf("enwiki", "Douglas Adams")
        link.badges.toList() shouldBe listOf("Q1")
        found.entity.siteLinks?.toMap()?.keys shouldBe setOf("enwiki")
    }

    @Test
    fun `a search says which entities match`() = runWiki { entities ->
        mock.canned["wbsearchentities"] =
            """{"search":[{"id":"P31","label":"instance of","description":"that class"}]}"""

        val hit = entities.search("instance", "fr", literal("property"), 3).await().single()

        listOf(hit.id, hit.label, hit.description) shouldBe listOf("P31", "instance of", "that class")
        val asked = last("wbsearchentities")
        listOf(asked["search"], asked["language"], asked["type"], asked["limit"]) shouldBe
            listOf("instance", "fr", "property", "3")
    }

    @Test
    fun `a search defaults to items and refuses what the wiki cannot search`() = runWiki { entities ->
        mock.canned["wbsearchentities"] = """{"search":[]}"""

        entities.search("x").await().size shouldBe 0
        last("wbsearchentities")["type"] shouldBe "item"
        last("wbsearchentities")["limit"] shouldBe ENTITY_SEARCH_LIMIT.toString()
        shouldThrow<Throwable> { entities.search("x", kind = literal("mediainfo")).await() }
        shouldThrow<IllegalArgumentException> { entities.search("x", kind = literal("word")).await() }
            .message!!
            .shouldContain("'lexeme'")
    }

    @Test
    fun `an edit sends every part of its options`() = runWiki { entities ->
        mock.canned["wbeditentity"] = saved

        val entity =
            entities
                .edit(
                    "Q7",
                    optionsOf(
                        "labels" to recordOf("en" to "Lava"),
                        "descriptions" to recordOf("en" to "Molten rock"),
                        "aliases" to recordOf("en" to arrayOf("Magma")),
                        "siteLinks" to recordOf("enwiki" to EntitySiteLink("enwiki", "Lava", arrayOf("Q1"))),
                        "statements" to recordOf("P9" to arrayOf(claim(noValueSnak("P9")))),
                        "summary" to "tidy",
                        "bot" to false,
                        "baseRevision" to 11.0,
                        "clear" to true,
                    ),
                )
                .await()

        entity.lastRevision shouldBe 12.0
        val sent = last("wbeditentity")
        listOf(sent["id"], sent["summary"], sent["baserevid"], sent["clear"], sent["bot"]) shouldBe
            listOf("Q7", "tidy", "11", "1", null)
        val data = JSON.parse<dynamic>(sent.getValue("data"))
        (data.labels.en.value.unsafeCast<Any?>()) shouldBe "Lava"
        (data.descriptions.en.value.unsafeCast<Any?>()) shouldBe "Molten rock"
        (data.aliases.en[0].value.unsafeCast<Any?>()) shouldBe "Magma"
        (data.sitelinks.enwiki.title.unsafeCast<Any?>()) shouldBe "Lava"
        (data.sitelinks.enwiki.badges[0].unsafeCast<Any?>()) shouldBe "Q1"
        (data.claims.P9[0].mainsnak.snaktype.unsafeCast<Any?>()) shouldBe "novalue"
    }

    @Test
    fun `creating names the kind and a bot's edit is marked unless told otherwise`() = runWiki { entities ->
        mock.canned["wbeditentity"] = saved

        entities.create(literal("item"), optionsOf("labels" to recordOf("en" to "Lava"))).await().id shouldBe
            "Q7"
        last("wbeditentity")["new"] shouldBe "item"
        last("wbeditentity")["bot"] shouldBe "1"
        last("wbeditentity")["token"] shouldBe "c+\\"
        shouldThrow<IllegalArgumentException> { entities.create(literal("word"), optionsOf()).await() }
    }

    @Test
    fun `a statement is set and removed`() = runWiki { entities ->
        mock.canned["wbsetclaim"] = savedClaim
        mock.canned["wbremoveclaims"] = """{"claims":["Q7${'$'}9"],"success":1}"""

        val claim = entities.setStatement("Q7", claim(noValueSnak("P9")), "add", 11.0).await()
        claim.id shouldBe "Q7$9"
        val sent = last("wbsetclaim")
        listOf(sent["summary"], sent["baserevid"], sent["bot"]) shouldBe listOf("add", "11", "1")
        (JSON.parse<dynamic>(sent.getValue("claim")).mainsnak.property.unsafeCast<Any?>()) shouldBe "P9"

        entities.removeStatements(arrayOf("Q7$9", "Q7$10"), "gone", 12.0).await()
        val removed = last("wbremoveclaims")
        listOf(removed["claim"], removed["summary"], removed["baserevid"]) shouldBe
            listOf("Q7$9|Q7$10", "gone", "12")
    }

    @Test
    fun `items and lexemes merge and an empty entity redirects`() = runWiki { entities ->
        mock.canned["wbmergeitems"] = """{"success":1}"""
        mock.canned["wblmergelexemes"] = """{"success":1}"""
        mock.canned["wbcreateredirect"] = """{"success":1}"""

        entities.mergeItems("Q1", "Q2", literal(arrayOf("description", "sitelink")), "dupe").await()
        val items = last("wbmergeitems")
        listOf(items["fromid"], items["toid"], items["ignoreconflicts"], items["summary"]) shouldBe
            listOf("Q1", "Q2", "description|sitelink", "dupe")

        entities.mergeLexemes("L1", "L2", "same word").await()
        val lexemes = last("wblmergelexemes")
        listOf(lexemes["source"], lexemes["target"], lexemes["summary"]) shouldBe
            listOf("L1", "L2", "same word")

        entities.redirect("Q3", "Q2").await()
        listOf(last("wbcreateredirect")["from"], last("wbcreateredirect")["to"]) shouldBe listOf("Q3", "Q2")
    }

    @Test
    fun `values are parsed by the repository`() = runWiki { entities ->
        mock.canned["wbparsevalue"] =
            """{"results":[{"raw":"1952","type":"quantity","value":{"amount":"+1952","unit":"1"}}]}"""

        val value = entities.parseValues("quantity", arrayOf("1952")).await().single()

        value.kind shouldBe "quantity"
        value.amount shouldBe "+1952"
        listOf(last("wbparsevalue")["datatype"], last("wbparsevalue")["values"]) shouldBe
            listOf("quantity", "1952")
    }

    @Test
    fun `a lexeme's lemmas language and category go in the edit and a new lexeme needs all three`() =
        runWiki { entities ->
            mock.canned["wbeditentity"] =
                """{"entity":{"type":"lexeme","id":"L7","lastrevid":3},"success":1}"""

            entities
                .create(
                    literal("lexeme"),
                    optionsOf(
                        "lemmas" to recordOf("en" to "lava"),
                        "lexemeLanguage" to "Q1860",
                        "lexicalCategory" to "Q1084",
                    ),
                )
                .await()
                .id shouldBe "L7"
            val data = JSON.parse<dynamic>(last("wbeditentity").getValue("data"))
            (data.lemmas.en.value.unsafeCast<Any?>()) shouldBe "lava"
            (data.language.unsafeCast<Any?>()) shouldBe "Q1860"
            (data.lexicalCategory.unsafeCast<Any?>()) shouldBe "Q1084"
            last("wbeditentity")["new"] shouldBe "lexeme"

            val writes = mock.requests.count { it["action"] == "wbeditentity" }
            shouldThrow<IllegalArgumentException> {
                    entities
                        .create(literal("lexeme"), optionsOf("lemmas" to recordOf("en" to "lava")))
                        .await()
                }
                .message shouldBe "a new lexeme needs a language"
            shouldThrow<IllegalArgumentException> {
                entities.edit("Q7", optionsOf("lexicalCategory" to "Q1084")).await()
            }
            mock.requests.count { it["action"] == "wbeditentity" } shouldBe writes
        }

    @Test
    fun `forms are added edited and removed with what each module takes`() = runWiki { entities ->
        mock.canned["wbladdform"] =
            """{"lastrevid":12,"success":1,"form":{"id":"L7-F2",
            "representations":{"en":{"language":"en","value":"lavas"}},"grammaticalFeatures":["Q146786"],
            "claims":[]}}"""
        mock.canned["wbleditformelements"] = mock.canned.getValue("wbladdform")
        mock.canned["wblremoveform"] = """{"lastrevid":14,"success":1}"""

        val added =
            entities
                .addForm(
                    "L7",
                    recordOf("en" to "lavas"),
                    optionsOf(
                        "grammaticalFeatures" to arrayOf("Q146786"),
                        "statements" to recordOf("P18" to arrayOf(claim(noValueSnak("P18")))),
                        "baseRevision" to 11.0,
                    ),
                )
                .await()
        listOf(added.form.id, added.revision, added.form.grammaticalFeatures.toList()) shouldBe
            listOf("L7-F2", 12.0, listOf("Q146786"))
        added.form.representations.toMap().getValue("en").value shouldBe "lavas"
        val sent = last("wbladdform")
        listOf(sent["lexemeId"], sent["baserevid"], sent["bot"], sent["summary"]) shouldBe
            listOf("L7", "11", "1", null)
        val data = JSON.parse<dynamic>(sent.getValue("data"))
        (data.representations.en.value.unsafeCast<Any?>()) shouldBe "lavas"
        (data.grammaticalFeatures[0].unsafeCast<Any?>()) shouldBe "Q146786"
        (data.claims.P18[0].mainsnak.snaktype.unsafeCast<Any?>()) shouldBe "novalue"

        entities.addForm("L7", recordOf("en" to "lavas")).await().revision shouldBe 12.0
        JSON.stringify(JSON.parse<dynamic>(last("wbladdform").getValue("data"))) shouldBe
            """{"representations":{"en":{"language":"en","value":"lavas"}}}"""

        entities
            .editForm(
                "L7-F2",
                optionsOf(
                    "representations" to recordOf("en" to "lavas"),
                    "grammaticalFeatures" to arrayOf<String>(),
                    "removeRepresentations" to arrayOf("en-gb"),
                    "baseRevision" to 12.0,
                ),
            )
            .await()
            .form
            .id shouldBe "L7-F2"
        val edited = last("wbleditformelements")
        listOf(edited["formId"], edited["baserevid"]) shouldBe listOf("L7-F2", "12")
        JSON.stringify(JSON.parse<dynamic>(edited.getValue("data"))) shouldBe
            """{"representations":{"en":{"language":"en","value":"lavas"},""" +
                """"en-gb":{"language":"en-gb","remove":""}},"grammaticalFeatures":[]}"""
        entities.editForm("L7-F2", optionsOf("removeRepresentations" to arrayOf("en"))).await()
        JSON.stringify(JSON.parse<dynamic>(last("wbleditformelements").getValue("data"))) shouldBe
            """{"representations":{"en":{"language":"en","remove":""}}}"""

        entities.removeForm("L7-F2", 13.0).await() shouldBe 14.0
        listOf(last("wblremoveform")["id"], last("wblremoveform")["baserevid"]) shouldBe listOf("L7-F2", "13")
        entities.removeForm("L7-F2").await() shouldBe 14.0
        last("wblremoveform")["baserevid"] shouldBe null
    }

    @Test
    fun `senses are added edited and removed with what each module takes`() = runWiki { entities ->
        mock.canned["wbladdsense"] =
            """{"lastrevid":15,"success":1,"sense":{"id":"L7-S1",
            "glosses":{"en":{"language":"en","value":"molten rock"}},"claims":[]}}"""
        mock.canned["wbleditsenseelements"] = mock.canned.getValue("wbladdsense")
        mock.canned["wblremovesense"] = """{"lastrevid":16,"success":1}"""

        val added =
            entities
                .addSense(
                    "L7",
                    recordOf("en" to "molten rock"),
                    optionsOf(
                        "statements" to recordOf("P18" to arrayOf(claim(noValueSnak("P18")))),
                        "baseRevision" to 14.0,
                    ),
                )
                .await()
        listOf(added.sense.id, added.revision) shouldBe listOf("L7-S1", 15.0)
        added.sense.glosses.toMap().getValue("en").value shouldBe "molten rock"
        val sent = last("wbladdsense")
        listOf(sent["lexemeId"], sent["baserevid"]) shouldBe listOf("L7", "14")
        (JSON.parse<dynamic>(sent.getValue("data"))
            .claims
            .P18[0]
            .mainsnak
            .property
            .unsafeCast<Any?>()) shouldBe "P18"
        entities.addSense("L7", recordOf("en" to "molten rock")).await().revision shouldBe 15.0

        entities
            .editSense(
                "L7-S1",
                optionsOf(
                    "glosses" to recordOf("en" to "molten rock"),
                    "removeGlosses" to arrayOf("de"),
                    "baseRevision" to 15.0,
                ),
            )
            .await()
            .sense
            .id shouldBe "L7-S1"
        val edited = last("wbleditsenseelements")
        listOf(edited["senseId"], edited["baserevid"]) shouldBe listOf("L7-S1", "15")
        JSON.stringify(JSON.parse<dynamic>(edited.getValue("data"))) shouldBe
            """{"glosses":{"en":{"language":"en","value":"molten rock"},""" +
                """"de":{"language":"de","remove":""}}}"""
        entities.editSense("L7-S1", optionsOf("glosses" to recordOf("en" to "lava"))).await()

        entities.removeSense("L7-S1", 16.0).await() shouldBe 16.0
        listOf(last("wblremovesense")["id"], last("wblremovesense")["baserevid"]) shouldBe
            listOf("L7-S1", "16")
        entities.removeSense("L7-S1").await() shouldBe 16.0
    }

    @Test
    fun `a wiki without WikibaseLexeme rejects saying the extension is missing`() = runWiki { entities ->
        mock.canned["wbladdsense"] =
            """{"errors":[{"code":"badvalue","module":"main","text":"Unrecognized value."}]}"""

        val failure = shouldThrow<Throwable> { entities.addSense("L7", recordOf("en" to "x")).await() }

        describeError(failure)?.kind shouldBe "missing-extension"
        describeError(failure)?.extension shouldBe "WikibaseLexeme"
    }

    @Test
    fun `constraints are checked by entity and by statement with what was found on each snak`() =
        runWiki { entities ->
            mock.canned["wbcheckconstraints"] =
                """{"wbcheckconstraints":{"Q42":{"claims":{"P136":[{"id":"Q42${'$'}1",
                  "mainsnak":{"hash":"m","results":[{"status":"violation","property":"P136",
                    "constraint":{"id":"P136${'$'}C","type":"Q21510865","typeLabel":"value-type constraint",
                      "link":"//www.wikidata.org/wiki/Property:P136"},
                    "message-html":"It isn&#039;t <b>one</b>."}]},
                  "qualifiers":{"P580":[{"hash":"q","results":[{"status":"something-new","property":"P580",
                    "constraint":{"id":"P580${'$'}C","type":"Q1"}}]}]}}]}}},"success":1}"""

            val found = entities.checkConstraints(arrayOf("Q42")).await().toMap()

            last("wbcheckconstraints")["id"] shouldBe "Q42"
            last("wbcheckconstraints")["status"] shouldBe "violation|warning|suggestion|bad-parameters"
            val [main, qualifier] = found.getValue("Q42").toList()
            listOf(
                main.statementId,
                main.property,
                main.place,
                main.snakProperty,
                main.status,
                main.message,
            ) shouldBe listOf("Q42${'$'}1", "P136", "main", "P136", "violation", "It isn't one.")
            listOf(
                main.constraint.id,
                main.constraint.type,
                main.constraint.typeLabel,
                main.constraint.link,
            ) shouldBe
                listOf(
                    "P136${'$'}C",
                    "Q21510865",
                    "value-type constraint",
                    "//www.wikidata.org/wiki/Property:P136",
                )
            listOf(qualifier.place, qualifier.snakProperty, qualifier.status, qualifier.message) shouldBe
                listOf("qualifier", "P580", "unknown", null)
            listOf(qualifier.constraint.typeLabel, qualifier.constraint.link) shouldBe listOf(null, null)

            val options = optionsOf<CheckConstraintsOptions>("statuses" to arrayOf("todo", "compliance"))
            val byStatement =
                entities.checkStatementConstraints(arrayOf("Q42${'$'}1"), options).await().toMap()

            last("wbcheckconstraints")["claimid"] shouldBe "Q42${'$'}1"
            last("wbcheckconstraints")["status"] shouldBe "compliance|todo"
            byStatement.keys shouldBe setOf("Q42${'$'}1")
            byStatement.getValue("Q42${'$'}1").size shouldBe 2
            val nonsense = optionsOf<CheckConstraintsOptions>("statuses" to arrayOf("nonsense"))
            shouldThrow<IllegalArgumentException> {
                    entities.checkConstraints(arrayOf("Q42"), nonsense).await()
                }
                .message!!
                .shouldContain("'bad-parameters'")
        }

    @Test
    fun `a wiki without WikibaseQualityConstraints rejects saying the extension is missing`() =
        runWiki { entities ->
            mock.canned["wbcheckconstraints"] =
                """{"errors":[{"code":"badvalue","module":"main","text":"Unrecognized value."}]}"""

            val failure =
                shouldThrow<Throwable> { entities.checkStatementConstraints(arrayOf("Q1${'$'}1")).await() }

            describeError(failure)?.kind shouldBe "missing-extension"
            describeError(failure)?.extension shouldBe "WikibaseQualityConstraints"
        }

    @Test
    fun `the batch size is what the repository takes and a kind is read off an id`() = runTest {
        ENTITY_BATCH_SIZE shouldBe 50
        listOf("Q1", "P1", "L1", "L1-F1", "L1-S1", "M1", "X1").map(::entityKind) shouldBe
            listOf("item", "property", "lexeme", "form", "sense", "mediainfo", "unknown")
    }
}

/** A table with [entries], as a TypeScript author writes one. */
fun <V> recordOf(vararg entries: Pair<String, V>): Record<String, V> = optionsOf(*entries)

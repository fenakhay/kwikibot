package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.testkit.MockTransport
import com.fenakhay.kwikibot.wikibase.value.EntityId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.test.runTest

class ConstraintCheckTest {

    private val adams = EntityId("Q42")
    private val genre = "Q42${'$'}0ff4aeeb-4fdb-56cf-5fe9-916e1bbbbc73"
    private val image = "Q42${'$'}F7E900F6-37B8-433C-A236-32E5CF8A5E20"

    /** One result as `CheckResultsRenderer` writes it, for the snak of [property]. */
    private fun result(
        property: String,
        status: String = "violation",
        message: String? = "A message.",
        claim: String? = null,
    ): String =
        """{"status":"$status","property":"$property",
           "constraint":{"id":"$property${'$'}C1","type":"Q21510865","typeLabel":"value-type constraint",
             "link":"//www.wikidata.org/wiki/Property:$property#$property${'$'}C1",
             "discussLink":"//www.wikidata.org/wiki/Property_talk:$property"}""" +
            (message?.let { ""","message-html":"$it"""" } ?: "") +
            (claim?.let { ""","claim":"$it"""" } ?: "") +
            ""","cached":{"maximumAgeInSeconds":8758}}"""

    /**
     * An answer for Q42 with a main snak, a qualifier and a reference snak to report on, and a statement with
     * nothing to report, as the extension's context cursors nest them.
     */
    private val answer =
        """{"wbcheckconstraints":{"Q42":{"claims":{
             "P136":[{"id":"$genre",
               "mainsnak":{"hash":"m1","results":[${result("P136", "bad-parameters", claim = genre)}]},
               "qualifiers":{"P2315":[{"hash":"q1","results":[${result("P2315", "warning")}]}]},
               "references":[{"hash":"r1","snaks":{"P887":[{"hash":"s1",
                 "results":[${result("P887", "suggestion")}]}]}}]}],
             "P18":[{"id":"$image","mainsnak":{"hash":"m2","results":[]}}]}}},
           "success":1}"""

    private fun expected(
        statement: String,
        property: String,
        place: ConstraintPlace,
        snakProperty: String,
        status: ConstraintStatus,
        message: String? = "A message.",
    ) =
        ConstraintResult(
            statementId = statement,
            property = EntityId(property),
            place = place,
            snakProperty = EntityId(snakProperty),
            status = status,
            constraint =
                Constraint(
                    id = "$snakProperty${'$'}C1",
                    type = EntityId("Q21510865"),
                    typeLabel = "value-type constraint",
                    link = "//www.wikidata.org/wiki/Property:$snakProperty#$snakProperty${'$'}C1",
                ),
            message = message,
        )

    @Test
    fun `an entity's results are read from its main snaks then qualifiers then references`() = runTest {
        val [service, transport] = repository { answer }

        val results = service.checkConstraints(listOf(adams))

        results shouldBe
            mapOf(
                adams to
                    listOf(
                        expected(
                            genre,
                            "P136",
                            ConstraintPlace.MAIN,
                            "P136",
                            ConstraintStatus.BAD_PARAMETERS,
                        ),
                        expected(genre, "P136", ConstraintPlace.QUALIFIER, "P2315", ConstraintStatus.WARNING),
                        expected(
                            genre,
                            "P136",
                            ConstraintPlace.REFERENCE,
                            "P887",
                            ConstraintStatus.SUGGESTION,
                        ),
                    )
            )
        val sent = transport.requests.single()
        sent.params shouldBe
            mapOf(
                "action" to "wbcheckconstraints",
                "id" to "Q42",
                "status" to "violation|warning|suggestion|bad-parameters",
            )
        sent.cacheable shouldBe false
    }

    @Test
    fun `a statement check is keyed by statement with an empty list for one with nothing to report`() =
        runTest {
            val [service, transport] = repository { answer }

            val results = service.checkStatementConstraints(listOf(genre, image, genre))

            results.keys shouldBe setOf(genre, image)
            results.getValue(genre).map { it.place } shouldBe
                listOf(ConstraintPlace.MAIN, ConstraintPlace.QUALIFIER, ConstraintPlace.REFERENCE)
            results.getValue(image).shouldBeEmpty()
            val sent = transport.requests.single()
            sent.params["claimid"] shouldBe "$genre|$image"
            sent.params.containsKey("id") shouldBe false
            sent.cacheable shouldBe false
        }

    @Test
    fun `ids go in batches of fifty with duplicates sent once`() = runTest {
        val ids = (1..120).map { EntityId("Q$it") }
        val [service, transport] =
            repository { request ->
                val names = request.params.getValue("id").split("|")
                """{"wbcheckconstraints":{${names.joinToString(",") { """"$it":{"claims":[]}""" }}},"success":1}"""
            }

        val results = service.checkConstraints(ids + ids.take(10))

        transport.requests.map { it.params.getValue("id").split("|").size } shouldBe listOf(50, 50, 20)
        transport.requests.first().params.getValue("id").split("|").first() shouldBe "Q1"
        results.keys shouldBe ids.toSet()
        results.values.all { it.isEmpty() } shouldBe true
    }

    @Test
    fun `statement ids go in batches of fifty too and their results are merged`() = runTest {
        val ids = (1..60).map { "Q1${'$'}$it" }
        val [service, transport] =
            repository { request ->
                val statements =
                    request.params.getValue("claimid").split("|").joinToString(",") {
                        """{"id":"$it","mainsnak":{"hash":"h","results":[${result("P31")}]}}"""
                    }
                """{"wbcheckconstraints":{"Q1":{"claims":{"P31":[$statements]}}},"success":1}"""
            }

        val results = service.checkStatementConstraints(ids)

        transport.requests.map { it.params.getValue("claimid").split("|").size } shouldBe listOf(50, 10)
        results.keys shouldBe ids.toSet()
        results.values.map { it.single().status }.toSet() shouldBe setOf(ConstraintStatus.VIOLATION)
    }

    @Test
    fun `statuses are sent in the extension's own order and spelling`() = runTest {
        val [service, transport] = repository { """{"wbcheckconstraints":{},"success":1}""" }

        service.checkConstraints(listOf(adams), setOf(ConstraintStatus.TODO, ConstraintStatus.COMPLIANCE))
        service.checkStatementConstraints(
            listOf(genre),
            ConstraintStatus.entries.toSet() - ConstraintStatus.UNKNOWN,
        )

        transport.requests.map { it.params["status"] } shouldBe
            listOf(
                "compliance|todo",
                listOf(
                        "compliance",
                        "violation",
                        "warning",
                        "suggestion",
                        "exception",
                        "not-in-scope",
                        "deprecated",
                        "bad-parameters",
                        "todo",
                    )
                    .joinToString("|"),
            )
    }

    @Test
    fun `no status or the unknown one is refused before anything is sent`() = runTest {
        val [service, transport] = repository { answer }

        shouldThrow<IllegalArgumentException> { service.checkConstraints(listOf(adams), emptySet()) }
        shouldThrow<IllegalArgumentException> {
            service.checkStatementConstraints(listOf(genre), setOf(ConstraintStatus.UNKNOWN))
        }
        transport.requests.shouldBeEmpty()
    }

    @Test
    fun `nothing to check sends nothing`() = runTest {
        val [service, transport] = repository { answer }

        service.checkConstraints(emptyList()).shouldBeEmpty()
        service.checkStatementConstraints(emptyList()).shouldBeEmpty()
        transport.requests.shouldBeEmpty()
    }

    @Test
    fun `every status the extension has is read and one it adds later is unknown`() = runTest {
        val statuses =
            listOf(
                "compliance",
                "violation",
                "warning",
                "suggestion",
                "exception",
                "not-in-scope",
                "deprecated",
                "bad-parameters",
                "todo",
                "unknown",
                "something-new",
            )
        val [service] =
            repository {
                val results = statuses.joinToString(",") { result("P31", it) }
                """{"wbcheckconstraints":{"Q42":{"claims":{"P31":[{"id":"$genre",
                 "mainsnak":{"hash":"h","results":[$results,{"property":"P31",
                   "constraint":{"id":"P31${'$'}C1","type":"Q1"}}]}}]}}}}"""
            }

        val read = service.checkConstraints(listOf(adams)).getValue(adams).map { it.status }

        read shouldBe ConstraintStatus.entries + ConstraintStatus.UNKNOWN + ConstraintStatus.UNKNOWN
    }

    @Test
    fun `an entity without statements or that does not exist has an empty list and one not asked for none`() =
        runTest {
            val [service] =
                repository { request ->
                    if ("id" in request.params) {
                        """{"wbcheckconstraints":{"Q999999999":{"claims":[]},"Q4115189":{},"Q5":[]},"success":1}"""
                    } else {
                        """{"wbcheckconstraints":[],"success":1}"""
                    }
                }

            service.checkConstraints(listOf(EntityId("Q999999999"), EntityId("Q4115189"))) shouldBe
                mapOf(
                    EntityId("Q999999999") to emptyList(),
                    EntityId("Q4115189") to emptyList(),
                )
            service.checkStatementConstraints(listOf(genre)).shouldBeEmpty()
        }

    @Test
    fun `an answer without the module's part is read as having found nothing`() = runTest {
        val [service] = repository { """{"success":1}""" }

        service.checkConstraints(listOf(adams)).shouldBeEmpty()
    }

    @Test
    fun `parts the extension may leave out are absent and the snak's property stands in`() = runTest {
        val [service] =
            repository {
                """{"wbcheckconstraints":{"Q42":{"claims":{"P31":[{"id":"$genre",
                     "qualifiers":{"P580":[{"hash":"q","results":[{"status":"compliance",
                       "constraint":{"id":"P580${'$'}C2","type":"Q21502838"}}]}]},
                     "references":[{"hash":"r"}],
                     "mainsnak":{"hash":"m"}}],
                   "P17":"not a list"}}}}"""
            }

        service.checkConstraints(listOf(adams)) shouldBe
            mapOf(
                adams to
                    listOf(
                        ConstraintResult(
                            statementId = genre,
                            property = EntityId("P31"),
                            place = ConstraintPlace.QUALIFIER,
                            snakProperty = EntityId("P580"),
                            status = ConstraintStatus.COMPLIANCE,
                            constraint = Constraint("P580${'$'}C2", EntityId("Q21502838"), null, null),
                            message = null,
                        )
                    )
            )
    }

    @Test
    fun `a statement reported on without its main snak is read from its qualifiers alone`() = runTest {
        val [service] =
            repository {
                """{"wbcheckconstraints":{"Q42":{"claims":{"P136":[{"id":"$genre",
                     "qualifiers":{"P2315":[{"hash":"q1","results":[${result("P2315", "warning")}]}]}}]}}}}"""
            }

        service.checkConstraints(listOf(adams)) shouldBe
            mapOf(
                adams to
                    listOf(
                        expected(genre, "P136", ConstraintPlace.QUALIFIER, "P2315", ConstraintStatus.WARNING)
                    )
            )
    }

    @Test
    fun `a result missing what the extension always writes is an error rather than a guess`() = runTest {
        val broken =
            listOf(
                """{"id":"$genre","mainsnak":{"hash":"m","results":[{"status":"violation"}]}}""" to
                    "constraint",
                """{"id":"$genre","mainsnak":{"hash":"m","results":[{"constraint":{"type":"Q1"}}]}}""" to
                    "id",
                """{"id":"$genre","mainsnak":{"hash":"m","results":[{"constraint":{"id":"P31"}}]}}""" to
                    "type",
                """{"mainsnak":{"hash":"m","results":[]}}""" to "id",
            )
        for ([statement, missing] in broken) {
            val [service] =
                repository { """{"wbcheckconstraints":{"Q42":{"claims":{"P31":[$statement]}}}}""" }

            val error = shouldThrow<WikiError.Api> { service.checkConstraints(listOf(adams)) }

            error.code shouldBe "badconstraintresult"
            error.module shouldBe "wbcheckconstraints"
            error.message.orEmpty().contains("'$missing'") shouldBe true
        }
    }

    @Test
    fun `a wiki without WikibaseQualityConstraints is reported as missing the extension`() = runTest {
        val modern = """{"errors":[{"code":"badvalue","module":"main","text":"Unrecognized value."}]}"""
        val older = """{"errors":[{"code":"unknown_action","text":"Unrecognized value."}]}"""

        for (refusal in listOf(modern, older)) {
            val [service] = repository { refusal }

            shouldThrow<WikiError.Configuration.MissingExtension> { service.checkConstraints(listOf(adams)) }
                .extension shouldBe "WikibaseQualityConstraints"
            shouldThrow<WikiError.Configuration.MissingExtension> {
                    service.checkStatementConstraints(listOf(genre))
                }
                .extension shouldBe "WikibaseQualityConstraints"
        }
    }

    @Test
    fun `the module's own refusals keep their codes`() = runTest {
        for (code in listOf("invalid-entity-id", "invalid-guid", "no-data", "badvalue")) {
            val [service] =
                repository {
                    """{"errors":[{"code":"$code","module":"wbcheckconstraints","text":"No."}]}"""
                }

            val error = shouldThrow<WikiError.Api> { service.checkConstraints(listOf(EntityId("foo"))) }

            error.code shouldBe code
        }
    }

    @Test
    fun `a message is plain text with its markup taken out and its references decoded`() {
        val html =
            "Values of <span class=\"wbqc-role\"><a title=\"Property:P887\" href=\"/wiki/Property:P887\">" +
                "based on heuristic</a></span> should be one of these, but it isn&#039;t: <ul>" +
                "<li><a href=\"/wiki/Q8366\">algorithm</a></li> <li class=\"x\">reasoning</li></ul>"

        plainText(html) shouldBe
            "Values of based on heuristic should be one of these, but it isn't: algorithm, reasoning"
        plainText("&quot;&amp;lt;b&amp;gt;&quot; &#x27;&#X41;&#66;&apos; &lt;i&gt;&nbsp;&gt;") shouldBe
            "\"&lt;b&gt;\" 'AB' <i> >"
        plainText("  &copy; &#99999999; &#xFFFFFFFF; &; & plain  ") shouldBe
            "&copy; &#99999999; &#xFFFFFFFF; &; & plain"
        plainText("<code>P31</code> needs a <b>value</b>") shouldBe "P31 needs a value"
        plainText("<ul><li>one</li> and <li>two</li>\n<li>three</li></ul>") shouldBe "one and two, three"
    }

    @Test
    fun `a message made of angle brackets with no end is read in one pass`() {
        val brackets = "<".repeat(200_000)

        val items = List(50_000) { "</li><li" }.joinToString("")
        val elapsed = measureTime {
            plainText(brackets) shouldBe brackets
            plainText(items)
        }

        (elapsed < LIMIT) shouldBe true
    }

    @Test
    fun `an entity service of anyone else's cannot check constraints unless it says how`() = runTest {
        val [api] = repository { answer }
        val service =
            object : EntityService by api {
                override suspend fun checkConstraints(
                    ids: Collection<EntityId>,
                    statuses: Set<ConstraintStatus>,
                ): Map<EntityId, List<ConstraintResult>> =
                    super<EntityService>.checkConstraints(ids, statuses)

                override suspend fun checkStatementConstraints(
                    statementIds: Collection<String>,
                    statuses: Set<ConstraintStatus>,
                ): Map<String, List<ConstraintResult>> =
                    super<EntityService>.checkStatementConstraints(statementIds, statuses)
            }

        shouldThrow<UnsupportedOperationException> { service.checkConstraints(listOf(adams)) }
            .message shouldBe "this EntityService cannot check constraints"
        shouldThrow<UnsupportedOperationException> { service.checkStatementConstraints(listOf(genre)) }
            .message shouldBe "this EntityService cannot check constraints"
    }

    /** A repository answering every request with what [answer] writes for it. */
    private fun repository(answer: (ApiRequest) -> String): Pair<EntityService, MockTransport> {
        val transport = MockTransport { request -> MockTransport.json(answer(request)) }
        return ApiEntityService(transport, TokenStore(transport)) to transport
    }

    private companion object {
        /** Far longer than one pass takes, far shorter than a regex that backtracks over every `<`. */
        val LIMIT = 5.seconds
    }
}

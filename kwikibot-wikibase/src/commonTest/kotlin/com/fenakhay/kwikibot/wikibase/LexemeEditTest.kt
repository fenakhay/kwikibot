package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.testkit.MockTransport
import com.fenakhay.kwikibot.wikibase.entity.Entity
import com.fenakhay.kwikibot.wikibase.entity.LanguageValue
import com.fenakhay.kwikibot.wikibase.value.DataValue
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Snak
import com.fenakhay.kwikibot.wikibase.value.Statement
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import kotlin.test.Test
import kotlin.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class LexemeEditTest {

    private val colour = EntityId("L1")
    private val plural = EntityId("Q146786")
    private val noun = EntityId("Q1084")
    private val english = EntityId("Q1860")
    private val noImage = Statement(Snak.NoValue(EntityId("P18")))

    /** A form as `FormSerializer` writes it, with the empty statement list PHP encodes as `[]`. */
    private val savedForm =
        """{"lastrevid":12,"success":1,"form":{"id":"L1-F3",
           "representations":{"en-gb":{"language":"en-gb","value":"colours"}},
           "grammaticalFeatures":["Q146786"],"claims":[]}}"""

    private val savedSense =
        """{"lastrevid":13,"success":1,"sense":{"id":"L1-S2",
           "glosses":{"en":{"language":"en","value":"a hue"}},
           "claims":{"P18":[{"mainsnak":{"snaktype":"novalue","property":"P18"},"type":"statement",
             "id":"L1-S2${'$'}4f2a","rank":"normal"}]}}}"""

    @Test
    fun `a new form is sent as wbladdform takes it and read back from its answer`() = runTest {
        val [service, transport] = repository(savedForm)

        val saved =
            service.addForm(
                colour,
                representations = mapOf("en-gb" to "colours"),
                grammaticalFeatures = listOf(plural),
                statements = mapOf(EntityId("P18") to listOf(noImage)),
                baseRevision = 11,
            )

        saved shouldBe
            SavedForm(
                Entity.Form(
                    EntityId("L1-F3"),
                    representations = mapOf("en-gb" to LanguageValue("en-gb", "colours")),
                    grammaticalFeatures = listOf(plural),
                ),
                revision = 12,
            )
        val sent = transport.write("wbladdform")
        sent.params - "data" shouldBe
            mapOf(
                "action" to "wbladdform",
                "lexemeId" to "L1",
                "bot" to "1",
                "baserevid" to "11",
                "assert" to "user",
                "token" to "T",
            )
        sent.data() shouldBe
            json(
                """{"representations":{"en-gb":{"language":"en-gb","value":"colours"}},
                   "grammaticalFeatures":["Q146786"],
                   "claims":{"P18":[{"type":"statement","mainsnak":{"property":"P18","snaktype":"novalue"},
                     "rank":"normal"}]}}"""
            )
    }

    @Test
    fun `a form edit sets and removes representations and replaces the features`() = runTest {
        val [service, transport] = repository(savedForm)

        val saved =
            service.editForm(
                EntityId("L1-F3"),
                representations = mapOf("en-gb" to "colours"),
                grammaticalFeatures = emptyList(),
                removeRepresentations = setOf("en-us"),
                baseRevision = 11,
            )

        saved.revision shouldBe 12
        val sent = transport.write("wbleditformelements")
        sent.params["formId"] shouldBe "L1-F3"
        sent.params["baserevid"] shouldBe "11"
        sent.data() shouldBe
            json(
                """{"representations":{"en-gb":{"language":"en-gb","value":"colours"},
                   "en-us":{"language":"en-us","remove":""}},"grammaticalFeatures":[]}"""
            )
    }

    @Test
    fun `a form edit that leaves the features alone does not send them`() = runTest {
        val [service, transport] = repository(savedForm)

        service.editForm(EntityId("L1-F3"), grammaticalFeatures = listOf(plural))
        service.editForm(EntityId("L1-F3"), removeRepresentations = setOf("en-us"))

        val [features, removal] = transport.writes("wbleditformelements")
        features.data() shouldBe json("""{"grammaticalFeatures":["Q146786"]}""")
        removal.data() shouldBe json("""{"representations":{"en-us":{"language":"en-us","remove":""}}}""")
        removal.params.containsKey("baserevid") shouldBe false
    }

    @Test
    fun `removing a form or a sense names it by id and answers the new revision`() = runTest {
        val [service, transport] = repository("""{"lastrevid":14,"success":1}""")

        service.removeForm(EntityId("L1-F3"), baseRevision = 13) shouldBe 14
        service.removeSense(EntityId("L1-S2")) shouldBe 14

        transport.write("wblremoveform").params - "token" shouldBe
            mapOf(
                "action" to "wblremoveform",
                "id" to "L1-F3",
                "bot" to "1",
                "baserevid" to "13",
                "assert" to "user",
            )
        transport.write("wblremovesense").params - "token" shouldBe
            mapOf("action" to "wblremovesense", "id" to "L1-S2", "bot" to "1", "assert" to "user")
    }

    @Test
    fun `a new sense is sent as wbladdsense takes it and read back with its statements`() = runTest {
        val [service, transport] = repository(savedSense)

        val saved =
            service.addSense(
                colour,
                glosses = mapOf("en" to "a hue"),
                statements = mapOf(EntityId("P18") to listOf(noImage)),
                baseRevision = 12,
            )

        saved.revision shouldBe 13
        saved.sense.id shouldBe EntityId("L1-S2")
        saved.sense.glosses shouldBe mapOf("en" to LanguageValue("en", "a hue"))
        saved.sense.statements.getValue(EntityId("P18")).single().id shouldBe "L1-S2${'$'}4f2a"
        val sent = transport.write("wbladdsense")
        sent.params["lexemeId"] shouldBe "L1"
        sent.params["baserevid"] shouldBe "12"
        sent.data() shouldBe
            json(
                """{"glosses":{"en":{"language":"en","value":"a hue"}},
                   "claims":{"P18":[{"type":"statement","mainsnak":{"property":"P18","snaktype":"novalue"},
                     "rank":"normal"}]}}"""
            )
    }

    @Test
    fun `a sense edit sets and removes glosses`() = runTest {
        val [service, transport] = repository(savedSense)

        service
            .editSense(EntityId("L1-S2"), glosses = mapOf("en" to "a hue"), removeGlosses = setOf("de"))
            .sense
            .id shouldBe EntityId("L1-S2")

        val sent = transport.write("wbleditsenseelements")
        sent.params["senseId"] shouldBe "L1-S2"
        sent.data() shouldBe
            json(
                """{"glosses":{"en":{"language":"en","value":"a hue"},
                   "de":{"language":"de","remove":""}}}"""
            )
    }

    @Test
    fun `a write of the wrong kind of entity is refused before anything is sent`() = runTest {
        val [service, transport] = repository(savedForm)
        val form = EntityId("L1-F1")
        val sense = EntityId("L1-S1")

        shouldThrow<IllegalArgumentException> { service.addForm(form, mapOf("en" to "x")) }.message shouldBe
            "L1-F1 is not a lexeme"
        shouldThrow<IllegalArgumentException> { service.addSense(EntityId("Q1"), mapOf("en" to "x")) }
        shouldThrow<IllegalArgumentException> { service.editForm(sense, mapOf("en" to "x")) }.message shouldBe
            "L1-S1 is not a form"
        shouldThrow<IllegalArgumentException> { service.editSense(form, mapOf("en" to "x")) }.message shouldBe
            "L1-F1 is not a sense"
        shouldThrow<IllegalArgumentException> { service.removeForm(colour) }
        shouldThrow<IllegalArgumentException> { service.removeSense(form) }
        transport.requests shouldBe emptyList()
    }

    @Test
    fun `a write that would change nothing is refused because the modules refuse empty data`() = runTest {
        val [service, transport] = repository(savedForm)

        shouldThrow<IllegalArgumentException> { service.addForm(colour, emptyMap()) }.message shouldBe
            "a new form needs a representation, a grammatical feature or a statement"
        shouldThrow<IllegalArgumentException> { service.addSense(colour, emptyMap()) }.message shouldBe
            "a new sense needs a gloss or a statement"
        shouldThrow<IllegalArgumentException> { service.editForm(EntityId("L1-F1")) }.message shouldBe
            "an edit of L1-F1 has to change something"
        shouldThrow<IllegalArgumentException> { service.editSense(EntityId("L1-S1")) }.message shouldBe
            "an edit of L1-S1 has to change something"
        transport.requests shouldBe emptyList()
    }

    @Test
    fun `terms the modules would trim to nothing or read two ways are refused`() = runTest {
        val [service, transport] = repository(savedForm)

        shouldThrow<IllegalArgumentException> { service.addForm(colour, mapOf("en" to " ")) }.message shouldBe
            "a representation cannot be blank, and the one in 'en' is"
        shouldThrow<IllegalArgumentException> { service.addSense(colour, mapOf("de" to "")) }.message shouldBe
            "a gloss cannot be blank, and the one in 'de' is"
        shouldThrow<IllegalArgumentException> {
                service.editSense(EntityId("L1-S1"), mapOf("en" to "hue"), removeGlosses = setOf("en"))
            }
            .message shouldBe "a gloss cannot be both set and removed in en"
        shouldThrow<IllegalArgumentException> {
                service.editForm(EntityId("L1-F1"), grammaticalFeatures = listOf(EntityId("L5")))
            }
            .message shouldBe "a grammatical feature has to be an item, and L5 is not one"
        transport.requests shouldBe emptyList()
    }

    @Test
    fun `statements on a new form or sense cannot carry ids`() = runTest {
        val [service, transport] = repository(savedForm)
        val identified = mapOf(EntityId("P18") to listOf(noImage.copy(id = "L1-F1${'$'}abc")))

        shouldThrow<IllegalArgumentException> {
                service.addForm(colour, mapOf("en" to "x"), statements = identified)
            }
            .message shouldBe "the statements on a new form cannot have ids, and L1-F1${'$'}abc do"
        shouldThrow<IllegalArgumentException> { service.addSense(colour, mapOf("en" to "x"), identified) }
        transport.requests shouldBe emptyList()
    }

    @Test
    fun `a wiki without WikibaseLexeme is reported as missing the extension`() = runTest {
        val modern = """{"errors":[{"code":"badvalue","module":"main","text":"Unrecognized value."}]}"""
        val older = """{"errors":[{"code":"unknown_action","text":"Unrecognized value."}]}"""

        for (answer in listOf(modern, older)) {
            val [service] = repository(answer)
            shouldThrow<WikiError.Configuration.MissingExtension> { service.removeSense(EntityId("L1-S1")) }
                .extension shouldBe "WikibaseLexeme"
        }
    }

    @Test
    fun `the modules' own refusals keep their codes and protection is a denied permission`() = runTest {
        suspend fun refusal(code: String, module: String = "wbladdform"): WikiError {
            val [service] = repository("""{"errors":[{"code":"$code","module":"$module","text":"No."}]}""")
            return shouldThrow<WikiError> { service.addForm(colour, mapOf("en" to "colour")) }
        }

        for (code in listOf("not-found", "editconflict", "bad-request", "unprocessable-request")) {
            val error = refusal(code)
            (error as WikiError.Api).code shouldBe code
            error.module shouldBe "wbladdform"
        }
        (refusal("badvalue") as WikiError.Api).code shouldBe "badvalue"
        for (code in listOf("protectedpage", "cascadeprotected", "protectednamespace", "cantedit")) {
            (refusal(code) as WikiError.Auth.PermissionDenied).detail shouldBe "No."
        }
        refusal("permissiondenied").shouldBeInstanceOf<WikiError.Auth.PermissionDenied>()
        refusal("readonly").shouldBeInstanceOf<WikiError.ReadOnly>()
    }

    @Test
    fun `an answer without what was saved is an error rather than an empty result`() = runTest {
        val [service] = repository("""{"success":1}""")

        shouldThrow<WikiError.Api> { service.addForm(colour, mapOf("en" to "x")) }.code shouldBe "noform"
        shouldThrow<WikiError.Api> { service.editSense(EntityId("L1-S1"), mapOf("en" to "x")) }.code shouldBe
            "nosense"
        shouldThrow<WikiError.Api> { service.removeForm(EntityId("L1-F1")) }.code shouldBe "norevision"
        val [noRevision] = repository("""{"success":1,"form":{"id":"L1-F1"}}""")
        shouldThrow<WikiError.Api> { noRevision.addForm(colour, mapOf("en" to "x")) }.code shouldBe
            "norevision"
    }

    @Test
    fun `a stale token is refreshed and the lexeme write retried`() = runTest {
        var writes = 0
        val transport = MockTransport { request ->
            when {
                request.params["meta"] == "tokens" ->
                    MockTransport.json("""{"query":{"tokens":{"csrftoken":"T"}}}""")
                writes++ == 0 -> MockTransport.json("""{"errors":[{"code":"badtoken","text":"Invalid."}]}""")
                else -> MockTransport.json(savedForm)
            }
        }

        ApiEntityService(transport, TokenStore(transport))
            .addForm(colour, mapOf("en" to "x"))
            .revision shouldBe 12
        writes shouldBe 2
    }

    @Test
    fun `the form data goes in a posted body with the token`() = runTest {
        val lock = Mutex()
        val sent = mutableListOf<Pair<HttpMethod, Map<String, String>>>()
        val engine = MockEngine { request ->
            val body = request.body.toByteArray().decodeToString()
            val params =
                (parseQueryString(request.url.encodedQuery).entries() + parseQueryString(body).entries())
                    .associate { it.key to it.value.first() }
            lock.withLock { sent += request.method to params }
            val answer =
                if (params["meta"] == "tokens") """{"query":{"tokens":{"csrftoken":"T+\\"}}}""" else savedForm
            respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val transport =
            KtorTransport(
                client = HttpClient(engine),
                endpoint = ApiEndpoint("www.wikidata.org"),
                userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
                retry = RetryPolicy.NONE,
            )

        ApiEntityService(transport, TokenStore(transport)).addForm(colour, mapOf("en-gb" to "colours & hues"))

        val [method, params] = lock.withLock { sent.last() }
        method shouldBe HttpMethod.Post
        params["action"] shouldBe "wbladdform"
        params["token"] shouldBe "T+\\"
        Json.parseToJsonElement(params.getValue("data")) shouldBe
            json("""{"representations":{"en-gb":{"language":"en-gb","value":"colours & hues"}}}""")
    }

    @Test
    fun `an edit of a lexeme sends its lemmas language and lexical category`() = runTest {
        val [service, transport] =
            repository("""{"entity":{"type":"lexeme","id":"L1","lastrevid":9},"success":1}""")

        val saved =
            service.edit(colour) {
                lemmas = mapOf("en-gb" to "colour", "en-us" to "color")
                lexemeLanguage = english
                lexicalCategory = noun
            }

        saved shouldBe Entity.Lexeme(colour, lastRevisionId = 9)
        transport.write("wbeditentity").data() shouldBe
            json(
                """{"lemmas":{"en-gb":{"language":"en-gb","value":"colour"},
                   "en-us":{"language":"en-us","value":"color"}},
                   "language":"Q1860","lexicalCategory":"Q1084"}"""
            )
    }

    @Test
    fun `a new lexeme is created with its three parts and refused without any of them`() = runTest {
        val [service, transport] =
            repository("""{"entity":{"type":"lexeme","id":"L9","lastrevid":1},"success":1}""")

        service
            .create(EntityId.Kind.LEXEME) {
                lemmas = mapOf("en" to "hue")
                lexemeLanguage = english
                lexicalCategory = noun
            }
            .id shouldBe EntityId("L9")
        transport.write("wbeditentity").params["new"] shouldBe "lexeme"

        val [refusing, untouched] = repository("{}")
        shouldThrow<IllegalArgumentException> {
                refusing.create(EntityId.Kind.LEXEME) {
                    lexemeLanguage = english
                    lexicalCategory = noun
                }
            }
            .message shouldBe "a new lexeme needs lemmas"
        shouldThrow<IllegalArgumentException> {
                refusing.create(EntityId.Kind.LEXEME) {
                    lemmas = mapOf("en" to "hue")
                    lexicalCategory = noun
                }
            }
            .message shouldBe "a new lexeme needs a language"
        shouldThrow<IllegalArgumentException> {
                refusing.create(EntityId.Kind.LEXEME) {
                    lemmas = mapOf("en" to "hue")
                    lexemeLanguage = english
                }
            }
            .message shouldBe "a new lexeme needs a lexical category"
        untouched.requests shouldBe emptyList()
    }

    @Test
    fun `lexeme parts on an entity that is not a lexeme are refused before anything is sent`() = runTest {
        val [service, transport] = repository("{}")

        shouldThrow<IllegalArgumentException> {
                service.edit(EntityId("Q42")) { lemmas = mapOf("en" to "x") }
            }
            .message shouldBe
            "only a lexeme has lemmas, a language and a lexical category, and ITEM is not one"
        shouldThrow<IllegalArgumentException> {
            service.create(EntityId.Kind.ITEM) { lexicalCategory = noun }
        }
        shouldThrow<IllegalArgumentException> { service.edit(EntityId("L1-F1")) { lexemeLanguage = english } }
        shouldThrow<IllegalArgumentException> { service.edit(colour) { lemmas = mapOf("en" to "  ") } }
            .message shouldBe "a lemma cannot be blank, and the one in 'en' is"
        shouldThrow<IllegalArgumentException> { service.edit(colour) { lexemeLanguage = EntityId("L2") } }
            .message shouldBe "a lexeme's language has to be an item, and L2 is not one"
        shouldThrow<IllegalArgumentException> { service.edit(colour) { lexicalCategory = EntityId("P31") } }
            .message shouldBe "a lexical category has to be an item, and P31 is not one"
        transport.requests shouldBe emptyList()
    }

    @Test
    fun `a new statement on a form or a sense is given an id of that form or sense`() = runTest {
        val [service, transport] =
            repository("""{"claim":{"mainsnak":{"snaktype":"novalue","property":"P18"}},"success":1}""")

        service.setStatement(EntityId("L1-F2"), noImage)
        service.setStatement(EntityId("L1-S1"), noImage)

        val [onForm, onSense] = transport.writes("wbsetclaim").map { it.claimId() }
        onForm shouldMatch Regex("""L1-F2\$[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}""")
        onSense shouldMatch Regex("""L1-S1\$[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}""")
    }

    @Test
    fun `a statement keeps its id on its own entity and is refused on another`() = runTest {
        val [service, transport] =
            repository("""{"claim":{"mainsnak":{"snaktype":"novalue","property":"P18"}},"success":1}""")
        val saved = noImage.copy(id = "l1-f2${'$'}0FBBFD13-4840-BE9B-FE4E-66AF032FF452")

        service.setStatement(EntityId("L1-F2"), saved)
        shouldThrow<IllegalArgumentException> { service.setStatement(EntityId("L1-F3"), saved) }
            .message shouldBe "statement ${saved.id} belongs to l1-f2, not to L1-F3"
        shouldThrow<IllegalArgumentException> { service.setStatement(EntityId("L1"), saved) }

        transport.writes("wbsetclaim").map { it.claimId() } shouldBe listOf(saved.id)
    }

    @Test
    fun `statements on forms and senses are removed by their ids`() = runTest {
        val [service, transport] = repository("""{"success":1}""")

        service.removeStatements(
            listOf("L1-F2${'$'}abc", "L1-S1${'$'}def"),
            summary = "tidy",
            baseRevision = 4,
        )

        transport.write("wbremoveclaims").params["claim"] shouldBe "L1-F2${'$'}abc|L1-S1${'$'}def"
    }

    @Test
    fun `an entity service of anyone else's cannot edit lexemes unless it says how`() = runTest {
        val [api] = repository("{}")
        val service =
            object : EntityService by api {
                override suspend fun addForm(
                    lexeme: EntityId,
                    representations: Map<String, String>,
                    grammaticalFeatures: List<EntityId>,
                    statements: Map<EntityId, List<Statement>>,
                    baseRevision: Long?,
                ): SavedForm =
                    super<EntityService>.addForm(
                        lexeme,
                        representations,
                        grammaticalFeatures,
                        statements,
                        baseRevision,
                    )

                override suspend fun editForm(
                    form: EntityId,
                    representations: Map<String, String>,
                    grammaticalFeatures: List<EntityId>?,
                    removeRepresentations: Set<String>,
                    baseRevision: Long?,
                ): SavedForm =
                    super<EntityService>.editForm(
                        form,
                        representations,
                        grammaticalFeatures,
                        removeRepresentations,
                        baseRevision,
                    )

                override suspend fun removeForm(form: EntityId, baseRevision: Long?): Long =
                    super<EntityService>.removeForm(form, baseRevision)

                override suspend fun addSense(
                    lexeme: EntityId,
                    glosses: Map<String, String>,
                    statements: Map<EntityId, List<Statement>>,
                    baseRevision: Long?,
                ): SavedSense = super<EntityService>.addSense(lexeme, glosses, statements, baseRevision)

                override suspend fun editSense(
                    sense: EntityId,
                    glosses: Map<String, String>,
                    removeGlosses: Set<String>,
                    baseRevision: Long?,
                ): SavedSense = super<EntityService>.editSense(sense, glosses, removeGlosses, baseRevision)

                override suspend fun removeSense(sense: EntityId, baseRevision: Long?): Long =
                    super<EntityService>.removeSense(sense, baseRevision)
            }

        val attempts =
            listOf<suspend () -> Any>(
                { service.addForm(colour, emptyMap()) },
                { service.editForm(EntityId("L1-F1")) },
                { service.removeForm(EntityId("L1-F1")) },
                { service.addSense(colour, emptyMap()) },
                { service.editSense(EntityId("L1-S1")) },
                { service.removeSense(EntityId("L1-S1")) },
            )
        for (attempt in attempts) {
            shouldThrow<UnsupportedOperationException> { attempt() }.message shouldBe
                "this EntityService cannot edit lexemes"
        }
    }

    @Test
    fun `a value pointing at a form or a sense is written with its type and without a number`() {
        val sense = DataValue.EntityRef(EntityId("L3625-S1"))

        EntityEncoder.encodeValue(sense) shouldBe
            json("""{"type":"wikibase-entityid","value":{"entity-type":"sense","id":"L3625-S1"}}""")
        EntityDecoder.decodeValue(EntityEncoder.encodeValue(sense)) shouldBe sense
    }

    /** A repository answering every write with [answer], and the transport recording what it was asked. */
    private fun repository(answer: String): Pair<EntityService, MockTransport> {
        val transport = MockTransport { request ->
            if (request.params["meta"] == "tokens") {
                MockTransport.json("""{"query":{"tokens":{"csrftoken":"T"}}}""")
            } else {
                MockTransport.json(answer)
            }
        }
        return ApiEntityService(transport, TokenStore(transport)) to transport
    }

    private fun MockTransport.writes(action: String): List<ApiRequest> = requests.filter {
        it.action == action
    }

    private fun MockTransport.write(action: String): ApiRequest = writes(action).single()

    private fun ApiRequest.data(): JsonElement = Json.parseToJsonElement(params.getValue("data"))

    private fun ApiRequest.claimId(): String? =
        EntityDecoder.decodeStatement(Json.parseToJsonElement(params.getValue("claim")).jsonObject).id

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject
}

package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.ApiExtensionService
import com.fenakhay.kwikibot.client.model.AbuseLogEntry
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.InterwikiMap
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.protocol.SiteInfo
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** Reading AbuseFilter's log: what is sent, what is read, and what a refusal comes to. */
class AbuseLogTest {

    private val wiki = WikiId("enwiki")
    private val page = PageRef(wiki, Title.Local(Namespace.MAIN, "Volcano"))

    @Test
    fun `the abuse log is asked for what was given`() = runTest {
        val sent = mutableListOf<Map<String, String>>()
        val service =
            service(installed = listOf("Abuse Filter")) { request ->
                if (request.url.parameters["action"] == "paraminfo") {
                    respondJson(abuseLogParamInfo(central = false))
                } else {
                    sent +=
                        request.url.parameters.entries().associate { [key, values] -> key to values.single() }
                    respondJson(ANSWER)
                }
            }

        val _ =
            service
                .abuseLog(
                    filters = setOf("3", "global-12"),
                    user = "Alice",
                    page = page,
                    order = TimeOrder.OLDEST_FIRST,
                    start = Instant.parse("2026-09-01T00:00:00Z"),
                    end = Instant.parse("2026-10-01T00:00:00.500Z"),
                    properties = AbuseLogProperty.entries.toSet(),
                    limit = 5,
                )
                .toList()

        val params = sent.single()
        params["list"] shouldBe "abuselog"
        params["aflfilter"] shouldBe "3|global-12"
        params["afluser"] shouldBe "Alice"
        params["afltitle"] shouldBe "Volcano"
        params["afldir"] shouldBe "newer"
        params["aflstart"] shouldBe "2026-09-01T00:00:00Z"
        params["aflend"] shouldBe "2026-10-01T00:00:00Z"
        params["aflprop"] shouldBe "ids|filter|user|title|action|details|result|timestamp|hidden|revid"
        params["afllimit"] shouldBe "5"
    }

    @Test
    fun `each abuse log entry is read with what the account may see of it`() = runTest {
        val service =
            service(installed = listOf("Abuse Filter")) { request ->
                if (request.url.parameters["action"] == "paraminfo") {
                    respondJson(abuseLogParamInfo(central = false))
                } else {
                    respondJson(ANSWER)
                }
            }

        val entries = service.abuseLog(properties = AbuseLogProperty.entries.toSet()).toList()

        val [caught, withheld] = entries
        caught.id shouldBe 41
        caught.filterId shouldBe "3"
        caught.filter shouldBe "Page blanking"
        caught.user shouldBe "Alice"
        caught.page?.title shouldBe Title.Local(Namespace.MAIN, "Volcano")
        caught.action shouldBe "edit"
        caught.result shouldBe listOf("warn", "tag")
        caught.timestamp shouldBe Instant.parse("2026-09-30T12:00:00Z")
        caught.revision shouldBe RevisionId(9001)
        caught.details?.keys shouldBe setOf("user_name", "added_lines")
        caught.hidden shouldBe false
        caught.wiki shouldBe null

        withheld.filterId shouldBe null
        withheld.page?.title shouldBe Title.Local(Namespace.TALK, "Volcano")
        withheld.result shouldBe emptyList()
        withheld.timestamp shouldBe null
        withheld.revision shouldBe null
        withheld.details shouldBe null
        withheld.hidden shouldBe true
    }

    @Test
    fun `the abuse log by default reads everything but the details newest first`() = runTest {
        val sent = mutableListOf<Map<String, String>>()
        val service =
            service(installed = listOf("Abuse Filter")) { request ->
                if (request.url.parameters["action"] == "paraminfo") {
                    respondJson("""{"paraminfo":{"modules":[]}}""")
                } else {
                    sent +=
                        request.url.parameters.entries().associate { [key, values] -> key to values.single() }
                    respondJson("""{"query":{"abuselog":[{"id":7}]}}""")
                }
            }

        val entry = service.abuseLog().toList().single()

        val params = sent.single()
        params["aflprop"] shouldBe "ids|filter|user|title|action|result|timestamp|hidden|revid"
        params["afldir"] shouldBe "older"
        params["afllimit"] shouldBe "max"
        listOf("aflfilter", "afluser", "afltitle", "aflstart", "aflend").filter { it in params } shouldBe
            emptyList()
        entry shouldBe AbuseLogEntry(id = 7)
    }

    @Test
    fun `the abuse log of a central wiki says which wiki each entry is from`() = runTest {
        val props = mutableListOf<String>()
        val service =
            service(installed = listOf("Abuse Filter")) { request ->
                if (request.url.parameters["action"] == "paraminfo") {
                    respondJson(abuseLogParamInfo(central = true))
                } else {
                    props += request.url.parameters["aflprop"].orEmpty()
                    respondJson(
                        """{"query":{"abuselog":[{"id":8,"filter_id":"global-12","wiki":"enwiki"},
                           {"id":9,"filter_id":"5","wiki":null},{"id":10,"filter_id":"6","wiki":""}]}}"""
                    )
                }
            }

        val entries = service.abuseLog(properties = setOf(AbuseLogProperty.FILTER)).toList()

        props.single() shouldBe "filter|ids|wiki"
        entries.map { it.filterId } shouldBe listOf("global-12", "5", "6")
        entries.map { it.wiki } shouldBe listOf(WikiId("enwiki"), null, null)
    }

    @Test
    fun `the abuse log is continued from where the wiki says and stops at the limit`() = runTest {
        val sent = mutableListOf<Map<String, String>>()
        val service =
            service(installed = listOf("Abuse Filter")) { request ->
                if (request.url.parameters["action"] == "paraminfo") {
                    respondJson("""{"paraminfo":{"modules":[]}}""")
                } else {
                    val params =
                        request.url.parameters.entries().associate { [key, values] -> key to values.single() }
                    sent += params
                    if ("continue" !in params) {
                        respondJson(
                            """{"continue":{"aflstart":"2026-09-30T11:00:00Z","continue":"-||"},
                               "query":{"abuselog":[{"id":3},{"id":2}]}}"""
                        )
                    } else {
                        respondJson("""{"query":{"abuselog":[{"id":1},{"id":0}]}}""")
                    }
                }
            }

        val all = service.abuseLog().toList()
        val firstThree = service.abuseLog(limit = 3).toList()

        all.map { it.id } shouldBe listOf(3L, 2L, 1L, 0L)
        sent[1]["aflstart"] shouldBe "2026-09-30T11:00:00Z"
        sent[1]["continue"] shouldBe "-||"
        firstThree.map { it.id } shouldBe listOf(3L, 2L, 1L)
        sent.size shouldBe 4
        sent[2]["afllimit"] shouldBe "3"
    }

    @Test
    fun `a wiki without AbuseFilter refuses the abuse log and is asked nothing`() = runTest {
        var requests = 0
        val service =
            service(installed = emptyList()) {
                requests++
                respondJson("{}")
            }

        val log = service.abuseLog()

        assertFailsWith<WikiError.Configuration.MissingExtension> { log.toList() }.extension shouldBe
            ExtensionService.ABUSE_FILTER
        requests shouldBe 0
    }

    @Test
    fun `asking for the details without the right is told which right is missing`() = runTest {
        val rights = mutableListOf<String>()
        val service = refusingAbuseLog(rights = """["read","abusefilter-log"]""") { rights += it }

        val missing =
            assertFailsWith<WikiError.Auth.MissingRight> {
                service.abuseLog(properties = setOf(AbuseLogProperty.DETAILS)).toList()
            }

        missing.right shouldBe "abusefilter-log-detail"
        rights shouldBe listOf("userinfo", "userinfo")
    }

    @Test
    fun `an account that may not read the abuse log is told so before the details`() = runTest {
        val service = refusingAbuseLog(rights = """["read"]""") {}

        assertFailsWith<WikiError.Auth.MissingRight> {
                service.abuseLog(properties = setOf(AbuseLogProperty.DETAILS)).toList()
            }
            .right shouldBe "abusefilter-log"
    }

    @Test
    fun `a refusal by an account holding the rights stays the refusal it was`() = runTest {
        val service = refusingAbuseLog(rights = """["read","abusefilter-log","abusefilter-log-detail"]""") {}

        assertFailsWith<WikiError.Auth.PermissionDenied> {
            service.abuseLog(filters = setOf("9"), properties = setOf(AbuseLogProperty.DETAILS)).toList()
        }
    }

    @Test
    fun `a refusal without the details asked for is not put down to the details right`() = runTest {
        val rights = mutableListOf<String>()
        val service = refusingAbuseLog(rights = """["read","abusefilter-log"]""") { rights += it }

        assertFailsWith<WikiError.Auth.PermissionDenied> { service.abuseLog(filters = setOf("9")).toList() }
        rights shouldBe listOf("userinfo")
    }

    @Test
    fun `an abuse log failure that is not a refusal is not looked into`() = runTest {
        var asked = 0
        val service =
            service(installed = listOf("Abuse Filter")) { request ->
                when {
                    request.url.parameters["action"] == "paraminfo" ->
                        respondJson("""{"paraminfo":{"modules":[]}}""")
                    request.url.parameters["meta"] == "userinfo" -> {
                        asked++
                        respondJson("""{"query":{"userinfo":{"rights":[]}}}""")
                    }
                    else -> respondJson("""{"error":{"code":"invalidtitle","info":"Bad title."}}""")
                }
            }

        assertFailsWith<WikiError.Api> { service.abuseLog().toList() }.code shouldBe "invalidtitle"
        asked shouldBe 0
    }

    @Test
    fun `an extension service of anyone else's cannot read the abuse log unless it says how`() = runTest {
        val api = service(installed = listOf("Abuse Filter")) { respondJson("{}") }
        val service =
            object : ExtensionService by api {
                override fun abuseLog(
                    filters: Set<String>,
                    user: String?,
                    page: PageRef?,
                    order: TimeOrder,
                    start: Instant?,
                    end: Instant?,
                    properties: Set<AbuseLogProperty>,
                    limit: Int?,
                ): Flow<AbuseLogEntry> =
                    super<ExtensionService>.abuseLog(
                        filters,
                        user,
                        page,
                        order,
                        start,
                        end,
                        properties,
                        limit,
                    )
            }

        assertFailsWith<UnsupportedOperationException> { service.abuseLog() }.message shouldBe
            "this ExtensionService cannot read the abuse log"
    }

    private fun TestScope.refusingAbuseLog(rights: String, asked: (String) -> Unit): ExtensionService =
        service(installed = listOf("Abuse Filter")) { request ->
            when {
                request.url.parameters["action"] == "paraminfo" ->
                    respondJson("""{"paraminfo":{"modules":[]}}""")
                request.url.parameters["meta"] == "userinfo" -> {
                    asked("userinfo")
                    respondJson("""{"query":{"userinfo":{"id":1,"name":"Bot","rights":$rights}}}""")
                }
                else ->
                    respondJson(
                        """{"error":{"code":"permissiondenied",
                           "info":"You don't have permission to do that."}}"""
                    )
            }
        }

    private fun abuseLogParamInfo(central: Boolean): String {
        val wiki = if (central) ",\"wiki\"" else ""
        return """{"paraminfo":{"modules":[{"name":"abuselog","path":"query+abuselog","prefix":"afl",
            "source":"Abuse Filter","parameters":[{"name":"prop","type":["action","details","filter","hidden",
            "ids","result","revid","timestamp","title","user"$wiki],"multi":true,
            "deprecatedvalues":[]}]}]}}"""
    }

    private fun TestScope.service(
        installed: List<String>,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): ExtensionService {
        val transport =
            KtorTransport(
                client = HttpClient(MockEngine(handler)),
                endpoint = ApiEndpoint("en.wikipedia.org"),
                userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
                retry = RetryPolicy.NONE,
            )

        return ApiExtensionService(
            transport = transport,
            tokens = TokenStore(transport),
            decoder = PageDecoder(wiki, NamespaceMap.CANONICAL),
            namespaces = NamespaceMap.CANONICAL,
            info =
                SiteInfo(
                    id = wiki,
                    siteName = "Wikipedia",
                    language = LangCode("en"),
                    server = "en.wikipedia.org",
                    articlePath = "/wiki/$1",
                    mainPage = "Main Page",
                    generator = "MediaWiki 1.47.0",
                    namespaces = NamespaceMap.CANONICAL,
                    interwiki = InterwikiMap.EMPTY,
                    extensions = installed,
                ),
        )
    }

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private companion object {
        /** An entry that shows everything, and one of a filter whose details the account may not see. */
        const val ANSWER =
            """{"query":{"abuselog":[
                           {"id":41,"filter_id":"3","filter":"Page blanking","user":"Alice","ns":0,
                            "title":"Volcano","action":"edit","result":"warn,tag",
                            "timestamp":"2026-09-30T12:00:00Z","revid":9001,
                            "details":{"user_name":"Alice","added_lines":["lava"]},"hidden":false},
                           {"id":40,"filter_id":"","filter":"Spam links","user":"192.0.2.1","ns":1,
                            "title":"Talk:Volcano","action":"move","result":"","revid":"","details":[],
                            "hidden":true}]}}"""
    }

    @Test
    fun `an abuse log entry that says nothing is one of which nothing is known`() = runTest {
        val service =
            service(installed = listOf("Abuse Filter")) { request ->
                if (request.url.parameters["action"] == "paraminfo") {
                    respondJson(abuseLogParamInfo(central = false))
                } else {
                    respondJson("""{"query":{"abuselog":[{}]}}""")
                }
            }

        service.abuseLog().toList() shouldBe listOf(AbuseLogEntry(id = 0))
    }
}

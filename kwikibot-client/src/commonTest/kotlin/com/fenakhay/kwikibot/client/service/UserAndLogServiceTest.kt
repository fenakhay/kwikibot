package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.ApiLogService
import com.fenakhay.kwikibot.client.internal.ApiUserService
import com.fenakhay.kwikibot.model.edit.Expiry
import com.fenakhay.kwikibot.model.log.LogDetails
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.ActivityDecoder
import com.fenakhay.kwikibot.protocol.decode.OptionSet
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.time.Duration
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class UserAndLogServiceTest {

    private val wiki = WikiId("enwiktionary")

    @Test
    fun `users are keyed by the name that was asked for`() = runTest {
        val transport = transport {
            respondJson(
                """{"query":{"users":[{"userid":1,"name":"Equinox","editcount":5,
                   "groups":["user"],"rights":["edit"]}]}}"""
            )
        }

        val found = users(transport).info(listOf("equinox"))

        found.keys shouldBe setOf("equinox")
        found.getValue("equinox").hasRight("edit") shouldBe true
    }

    @Test
    fun `a blocked account carries its block`() = runTest {
        val transport = transport {
            respondJson(
                """{"query":{"users":[{"userid":2,"name":"Spammer","blockid":9,
                   "blockedby":"Admin","blockreason":"spam","blockexpiry":"infinity"}]}}"""
            )
        }

        val user = users(transport).info(listOf("Spammer")).getValue("Spammer")

        user.isBlocked shouldBe true
        checkNotNull(user.block).isInfinite shouldBe true
        checkNotNull(user.block).by shouldBe "Admin"
    }

    @Test
    fun `the session reports the rights it actually has`() = runTest {
        val transport = transport {
            respondJson(
                """{"query":{"userinfo":{"id":7,"name":"FenaBot","groups":["bot"],
                   "rights":["edit","bot"],"editcount":12}}}"""
            )
        }

        val me = users(transport).current()

        me.name shouldBe "FenaBot"
        me.hasRight("bot") shouldBe true
        me.hasRight("delete") shouldBe false
    }

    @Test
    fun `new talk page messages are asked of the wiki each time in either format`() = runTest {
        val answers =
            ArrayDeque(
                listOf(
                    """{"query":{"userinfo":{"id":7,"name":"FenaBot","messages":true}}}""",
                    """{"query":{"userinfo":{"id":7,"name":"FenaBot","messages":false}}}""",
                    """{"query":{"userinfo":{"id":7,"name":"FenaBot","messages":""}}}""",
                    """{"query":{"userinfo":{"id":7,"name":"FenaBot"}}}""",
                )
            )
        val asked = mutableListOf<String?>()
        val transport = transport { request ->
            asked += request.url.parameters["uiprop"]
            respondJson(answers.removeFirst())
        }
        val users = users(transport)

        listOf(
            users.hasNewMessages(),
            users.hasNewMessages(),
            users.hasNewMessages(),
            users.hasNewMessages(),
        ) shouldBe listOf(true, false, true, false)
        asked shouldBe List(4) { "hasmsg" }
    }

    @Test
    fun `a session the wiki says nothing about is read as logged out`() = runTest {
        val transport = transport { respondJson("""{"query":{}}""") }

        val me = users(transport).current()

        me.isAnonymous shouldBe true
        me.name shouldBe ""
    }

    @Test
    fun `every account is listed in name order asking only for what allusers knows`() = runTest {
        var asked = Parameters.Empty
        val transport = transport { request ->
            asked = request.url.parameters
            respondJson(
                """{"query":{"allusers":[
                   {"userid":1,"name":"Equinox","editcount":5,"groups":["user","sysop"]},
                   {"userid":2,"name":"Erutuon","editcount":9,"groups":["user"]}]}}"""
            )
        }

        val accounts = users(transport).allUsers().toList()

        accounts.map { it.name } shouldBe listOf("Equinox", "Erutuon")
        accounts.first().groups shouldContain "sysop"
        asked["list"] shouldBe "allusers"
        asked["auprop"] shouldBe "blockinfo|groups|rights|editcount|registration"
        asked["aulimit"] shouldBe "max"
        listOf("aufrom", "auto", "auprefix", "augroup", "auwitheditsonly", "auexcludetemp").forEach {
            asked.contains(it) shouldBe false
        }
    }

    @Test
    fun `the account list is narrowed by the wiki and stops at its limit`() = runTest {
        val asked = mutableListOf<Parameters>()
        val transport = transport { request ->
            asked += request.url.parameters
            respondJson(
                """{"continue":{"aufrom":"Ebc","continue":"-||"},"query":{"allusers":[
                   {"userid":1,"name":"Eaa"},{"userid":2,"name":"Ebb"}]}}"""
            )
        }

        val accounts =
            users(transport)
                .allUsers(
                    from = "E",
                    to = "F",
                    prefix = "E",
                    group = setOf("bot", "sysop"),
                    withEditsOnly = true,
                    excludeTemporary = true,
                    limit = 1,
                )
                .toList()

        accounts.map { it.name } shouldBe listOf("Eaa")
        val sent = asked.single()
        sent["aufrom"] shouldBe "E"
        sent["auto"] shouldBe "F"
        sent["auprefix"] shouldBe "E"
        sent["augroup"] shouldBe "bot|sysop"
        sent["auwitheditsonly"] shouldBe "1"
        sent["auexcludetemp"] shouldBe "1"
        sent["aulimit"] shouldBe "1"
    }

    @Test
    fun `contributions are decoded with their pages`() = runTest {
        val transport = transport {
            respondJson(
                """{"query":{"usercontribs":[
                   {"userid":1,"user":"FenaBot","pageid":3,"revid":10,"parentid":0,"ns":0,
                    "title":"volcano","timestamp":"2026-08-01T00:00:00Z","new":true,
                    "comment":"c","size":80,"sizediff":80}]}}"""
            )
        }

        val edits = users(transport).contributions("FenaBot").toList()

        edits.single().page.title.text shouldBe "volcano"
        edits.single().isNew shouldBe true
        edits.single().sizeChange shouldBe 80
    }

    @Test
    fun `contribution filters are applied by the wiki`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson("""{"query":{"usercontribs":[]}}""")
        }

        users(transport)
            .contributions(
                "FenaBot",
                show = OptionSet().on("new").off("minor"),
            )
            .toList()

        url.contains("ucshow=new%7C%21minor") shouldBe true
    }

    @Test
    fun `no filter means no show parameter at all`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson("""{"query":{"usercontribs":[]}}""")
        }

        users(transport).contributions("FenaBot").toList()

        url.contains("ucshow") shouldBe false
    }

    @Test
    fun `a block states its expiry and what it prevents`() = runTest {
        var body = ""
        val transport = transport { request ->
            if (request.url.parameters["meta"] == "tokens") {
                respondJson("""{"query":{"tokens":{"csrftoken":"T"}}}""")
            } else {
                body = request.body.toByteArray().decodeToString()
                respondJson("""{"block":{"user":"Spammer","expiry":"infinite"}}""")
            }
        }

        users(transport).block("Spammer", reason = "spam", expiry = Expiry.Never)

        body.contains("action=block") shouldBe true
        body.contains("expiry=infinity") shouldBe true
        body.contains("nocreate=1") shouldBe true
        body.contains("anononly=0") shouldBe true
    }

    @Test
    fun `blocks are enumerated with their targets`() = runTest {
        val transport = transport {
            respondJson(
                """{"query":{"blocks":[
                   {"id":25494340,"user":"203.0.113.5","by":"Admin",
                    "timestamp":"2026-09-01T03:12:47Z","expiry":"2026-09-02T03:12:47Z",
                    "reason":"Autoblocked","automatic":true},
                   {"id":25494341,"user":"203.0.113.0/24","by":"Admin",
                    "timestamp":"2026-09-01T03:00:00Z","expiry":"infinity","reason":"range"}]}}"""
            )
        }

        val blocks = users(transport).blocks().toList()

        blocks.first().target shouldBe "203.0.113.5"
        blocks.first().isAutomatic shouldBe true
        blocks.first().info.by shouldBe "Admin"
        blocks.last().isRange shouldBe true
        blocks.last().info.isInfinite shouldBe true
    }

    @Test
    fun `a suppressed target is absent rather than empty`() = runTest {
        val transport = transport {
            respondJson("""{"query":{"blocks":[{"id":1,"by":"Admin","reason":"x"}]}}""")
        }

        users(transport).blocks().toList().single().target.shouldBeNull()
    }

    @Test
    fun `the block list can be narrowed to kinds and targets`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson("""{"query":{"blocks":[]}}""")
        }

        users(transport)
            .blocks(
                users = listOf("203.0.113.5"),
                show = OptionSet().on("ip").off("temp"),
            )
            .toList()

        url.contains("bkusers=203.0.113.5") shouldBe true
        url.contains("bkshow=ip%7C%21temp") shouldBe true
    }

    @Test
    fun `a log query asks for the log it was given`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson(
                """{"query":{"logevents":[{"logid":1,"ns":0,"title":"a","type":"move",
                   "action":"move","user":"u","timestamp":"2026-08-01T00:00:00Z","comment":"c",
                   "params":{"target_ns":0,"target_title":"b","suppressredirect":true}}]}}"""
            )
        }

        val events = logs(transport).events(type = "move", limit = 1).toList()

        url.contains("letype=move") shouldBe true
        val details = events.single().details.shouldBeInstanceOf<LogDetails.Move>()
        details.target.text shouldBe "b"
        details.suppressedRedirect shouldBe true
    }

    @Test
    fun `an action names its own log so the type is not sent alongside it`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson("""{"query":{"logevents":[]}}""")
        }

        logs(transport).events(type = "move", action = "move_redir").toList()

        url.contains("leaction=move_redir") shouldBe true
        url.contains("letype=") shouldBe false
    }

    @Test
    fun `excluding bots and minor edits is sent as one show parameter`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson("""{"query":{"recentchanges":[]}}""")
        }

        logs(transport)
            .recentChanges(
                namespaces = setOf(Namespace.MAIN),
                show = OptionSet().off("bot").off("minor"),
            )
            .toList()

        url.contains("rcshow=%21bot%7C%21minor") shouldBe true
        url.contains("rcnamespace=0") shouldBe true
    }

    @Test
    fun `a tag filter and top-only reach the wire`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson("""{"query":{"recentchanges":[]}}""")
        }

        logs(transport).recentChanges(tag = "mw-reverted", topOnly = true).toList()

        url.contains("rctag=mw-reverted") shouldBe true
        url.contains("rctoponly=1") shouldBe true
    }

    @Test
    fun `the watchlist is read as changes not as titles`() = runTest {
        var url = ""
        val transport = transport { request ->
            url = request.url.toString()
            respondJson("""{"query":{"watchlist":[]}}""")
        }

        logs(transport).watchlistChanges(allRevisions = true).toList()

        url.contains("list=watchlist") shouldBe true
        url.contains("wlallrev=1") shouldBe true
    }

    /** MediaWiki refuses `rcprop=patrolled` to such a session, failing the whole query. */
    @Test
    fun `a session without the patrol right is not refused its recent changes`() = runTest {
        val sent = mutableMapOf<String, List<String>>()
        val transport = transport { request ->
            val list = request.url.parameters["list"].orEmpty()
            sent[list] = request.url.parameters[PROPS.getValue(list)].orEmpty().split('|')
            respondJson(
                """{"query":{"$list":[{"type":"edit","rcid":1,"ns":0,"title":"volcano",
                   "timestamp":"2026-08-01T00:00:00Z","user":"Alice","comment":"c"}]}}"""
            )
        }

        val change = logs(transport, ANONYMOUS).recentChanges().toList().single()
        logs(transport, Identity("FenaBot", 7, rights = setOf("edit"))).watchlistChanges().toList()

        sent.getValue("recentchanges") shouldNotContain "patrolled"
        sent.getValue("watchlist") shouldNotContain "patrol"
        sent.getValue("recentchanges") shouldContain "ids"
        change.patrolled.shouldBeNull()
        change.isPatrolled shouldBe false
    }

    @Test
    fun `a session with the patrol right asks whether each change was patrolled`() = runTest {
        val sent = mutableMapOf<String, List<String>>()
        val transport = transport { request ->
            val list = request.url.parameters["list"].orEmpty()
            sent[list] = request.url.parameters[PROPS.getValue(list)].orEmpty().split('|')
            respondJson(
                """{"query":{"$list":[
                   {"type":"edit","rcid":1,"ns":0,"title":"volcano","timestamp":"2026-08-01T00:00:00Z",
                    "user":"Alice","comment":"c","patrolled":true},
                   {"type":"edit","rcid":2,"ns":0,"title":"lava","timestamp":"2026-08-01T00:00:01Z",
                    "user":"Bob","comment":"c","patrolled":false}]}}"""
            )
        }
        val patroller = Identity("FenaBot", 7, rights = setOf("edit", "patrol"))

        val changes = logs(transport, patroller).recentChanges().toList()
        val watched = logs(transport, patroller).watchlistChanges().toList()

        sent.getValue("recentchanges") shouldContain "patrolled"
        sent.getValue("watchlist") shouldContain "patrol"
        changes.map { it.patrolled } shouldBe listOf(true, false)
        changes.map { it.isPatrolled } shouldBe listOf(true, false)
        watched.map { it.patrolled } shouldBe listOf(true, false)
    }

    @Test
    fun `patrolmarks alone is enough to ask for the patrol flag`() = runTest {
        var props = emptyList<String>()
        val transport = transport { request ->
            props = request.url.parameters["rcprop"].orEmpty().split('|')
            respondJson("""{"query":{"recentchanges":[]}}""")
        }

        logs(transport, Identity("FenaBot", 7, rights = setOf("patrolmarks"))).recentChanges().toList()

        props shouldContain "patrolled"
    }

    /**
     * The defaults are public API: `block()` without them must still send a usable request, and "prevent
     * account creation" defaulting to off would be a quiet safety hole.
     */
    @Test
    fun `a block relies on its defaults when only a reason is given`() = runTest {
        var body = ""
        val transport = transport { request ->
            if (request.url.parameters["meta"] == "tokens") {
                respondJson("""{"query":{"tokens":{"csrftoken":"T"}}}""")
            } else {
                body = request.body.toByteArray().decodeToString()
                respondJson("""{"block":{"user":"Spammer"}}""")
            }
        }

        users(transport).block("Spammer", reason = "spam")

        body.contains("expiry=infinity") shouldBe true
        body.contains("nocreate=1") shouldBe true
        body.contains("autoblock=1") shouldBe true
        body.contains("anononly=0") shouldBe true
    }

    @Test
    fun `unblocking needs no reason`() = runTest {
        var body = ""
        val transport = transport { request ->
            if (request.url.parameters["meta"] == "tokens") {
                respondJson("""{"query":{"tokens":{"csrftoken":"T"}}}""")
            } else {
                body = request.body.toByteArray().decodeToString()
                respondJson("""{"unblock":{"user":"Spammer"}}""")
            }
        }

        users(transport).unblock("Spammer")

        body.contains("action=unblock") shouldBe true
        body.contains("user=Spammer") shouldBe true
    }

    private fun TestScope.transport(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): MediaWikiTransport =
        KtorTransport(
            client = HttpClient(MockEngine(handler)),
            endpoint = ApiEndpoint("en.wiktionary.org"),
            userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
            throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource),
            retry = RetryPolicy.NONE,
        )

    @Test
    fun `changing group membership uses its own token type not csrf`() = runTest {
        var asked = ""
        var body = ""
        val transport = transport { request ->
            if (request.url.parameters["meta"] == "tokens") {
                asked = request.url.parameters["type"].orEmpty()
                respondJson("""{"query":{"tokens":{"userrightstoken":"UR"}}}""")
            } else {
                body = request.body.toByteArray().decodeToString()
                respondJson("""{"userrights":{"user":"Someone","added":["sysop"]}}""")
            }
        }

        users(transport).changeRights("Someone", add = setOf("sysop"), reason = "RfA")

        asked shouldBe "userrights"
        body shouldContain "token=UR"
        body shouldContain "add=sysop"
    }

    @Test
    fun `a change that neither adds nor removes anything is refused`() = runTest {
        val transport = transport { respondJson("{}") }

        shouldThrow<IllegalArgumentException> { users(transport).changeRights("Someone") }
    }

    private fun users(transport: MediaWikiTransport): UserService =
        ApiUserService(
            transport = transport,
            tokens = TokenStore(transport),
            activity = ActivityDecoder(PageDecoder(wiki, NamespaceMap.CANONICAL)),
        )

    private fun logs(transport: MediaWikiTransport, identity: Identity = ANONYMOUS): LogService =
        ApiLogService(
            transport = transport,
            activity = ActivityDecoder(PageDecoder(wiki, NamespaceMap.CANONICAL)),
            namespaces = NamespaceMap.CANONICAL,
            identity = identity,
        )

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private companion object {
        /** A client that has not logged in: an address, with no rights. */
        val ANONYMOUS = Identity("192.0.2.1", 0)

        /** The parameter each activity list takes its properties under. */
        val PROPS = mapOf("recentchanges" to "rcprop", "watchlist" to "wlprop")
    }
}

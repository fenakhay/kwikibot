package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.NonInteractive
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlinx.coroutines.test.runTest

/** Logins given for each wiki an account opens, refused outside the wikis they are for, and dropped. */
class AccountsScopeTest {

    private val english = ApiEndpoint("en.wiktionary.org")
    private val german = ApiEndpoint("de.wiktionary.org")
    private val elsewhere = ApiEndpoint("wiki.example.org")

    /** Each request a mock wiki answered: the host it went to, and the `Authorization` header it carried. */
    private val sent = mutableListOf<Pair<String, String?>>()

    private val logins = mutableListOf<Credentials>()

    private fun accounts(credentials: (String?, ApiEndpoint) -> Credentials?): Accounts =
        Accounts(
            WikiConfig(
                userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO),
                retry = RetryPolicy.NONE,
            ),
            credentials,
            clients = { config, login ->
                logins += login
                WikiClient(
                    config,
                    login,
                    engine =
                        MockEngine { request ->
                            sent += request.url.host to request.headers[HttpHeaders.Authorization]
                            val body = request.body.toByteArray().decodeToString() + request.url.encodedQuery
                            val answer =
                                if ("userinfo" in body) {
                                    """{"query":{"userinfo":{"id":5,"name":"FleetBot","groups":["bot"]}}}"""
                                } else {
                                    SITE_INFO
                                }
                            respond(
                                answer,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        },
                )
            },
        )

    @Test
    fun `each wiki gets the login given for it and no other wiki's`() = runTest {
        val asked = mutableListOf<Pair<String?, String>>()
        val accounts = accounts { account, endpoint ->
            asked += account to endpoint.server
            Credentials.OAuth2(if (endpoint == elsewhere) "elsewhere's token" else "wikimedia token")
        }

        accounts.wiki(english, "one")
        accounts.wiki(german, "one")
        accounts.wiki(elsewhere, "one")
        accounts.wiki(english, "one")

        asked shouldBe
            listOf("one" to "en.wiktionary.org", "one" to "de.wiktionary.org", "one" to "wiki.example.org")
        logins shouldBe listOf(Credentials.OAuth2("wikimedia token"), Credentials.OAuth2("elsewhere's token"))
        sent.filter { it.first == "wiki.example.org" }.map { it.second }.toSet() shouldBe
            setOf("Bearer elsewhere's token")
        sent.filter { it.first != "wiki.example.org" }.map { it.second }.toSet() shouldBe
            setOf("Bearer wikimedia token")
        accounts.close()
    }

    @Test
    fun `an account refused on a wiki sends nothing there and fails what asked`() = runTest {
        val accounts = accounts { account, endpoint ->
            if (endpoint == elsewhere) null else Credentials.OAuth2("token-$account")
        }

        assertFailsWith<IllegalStateException> { accounts.wiki(elsewhere, "one") }.message shouldBe
            "the account 'one' may not be used on wiki.example.org"
        assertFailsWith<IllegalStateException> { accounts.wiki(elsewhere) }.message shouldBe
            "the default account may not be used on wiki.example.org"
        accounts.wiki(english, "one")

        sent.map { it.first }.toSet() shouldBe setOf("en.wiktionary.org")
        logins shouldBe listOf(Credentials.OAuth2("token-one"))
        accounts.close()
    }

    @Test
    fun `a forgotten account logs in afresh and a wiki already handed out keeps working`() = runTest {
        var token = "old"
        val accounts = accounts { _, _ -> Credentials.OAuth2(token) }
        val before = accounts.wiki(english, "one")

        token = "new"
        accounts.forget("ONE") shouldBe true
        val after = accounts.wiki(english, "one")
        sent.clear()
        before.transport.call(ApiRequest.of("query", "meta" to "siteinfo"))

        (after === before) shouldBe false
        logins shouldBe listOf(Credentials.OAuth2("old"), Credentials.OAuth2("new"))
        sent.single().second shouldBe "Bearer old"
        accounts.forget("two") shouldBe false
        accounts.forget(null) shouldBe false
        accounts.close()
        assertFails { before.transport.call(ApiRequest.of("query", "meta" to "siteinfo")) }
    }

    @Test
    fun `accounts given one login for every wiki keep working as before`() = runTest {
        val accounts =
            Accounts(
                WikiConfig(UserAgent("TestBot", "1.0", "https://example.org/TestBot")),
                credentials = { account -> Credentials.OAuth2("token-$account") },
                clients = { _, login ->
                    logins += login
                    error("not logging in")
                },
            )

        assertFailsWith<IllegalStateException> { accounts.wiki(english, "one") }
        assertFailsWith<IllegalStateException> { accounts.wiki(elsewhere, "one") }

        logins shouldBe List(2) { Credentials.OAuth2("token-one") }
        accounts.close()
    }

    @Test
    fun `a command line given credentials in code runs each bot on what they give and nothing else`() =
        runTest {
            val ran = mutableListOf<String>()
            val bots =
                listOf(
                    FleetTestBot("a", account = "one") { ran += it.wiki.identity.name },
                    FleetTestBot("b") { ran += it.wiki.identity.name },
                )
            val out = mutableListOf<String>()

            start()
                .runCommand(
                    bots,
                    NonInteractive(),
                    {},
                    accounts { a, _ -> Credentials.OAuth2("t-$a") },
                ) shouldBe 0
            start()
                .runCommand(
                    bots,
                    NonInteractive(),
                    { out += it },
                    start().accountsWith { _, _ -> null },
                ) shouldBe 1

            ran shouldBe listOf("FleetBot", "FleetBot")
            sent.map { it.second }.toSet() shouldBe setOf("Bearer t-one", "Bearer t-null")
            out shouldContain "[a] failed: the account 'one' may not be used on en.wiktionary.org"
            out shouldContain "[b] failed: the default account may not be used on en.wiktionary.org"
        }

    private fun start(): BotStart =
        BotStart(
            FakeWiki(FakePageService("User:FakeBot/Stop" to "false")),
            CommonOptions(),
            listOf("run", "--all"),
            BotConfig.parse("[bot]\nname = \"T\"\nversion = \"1\"\ncontact = \"https://example.org\""),
        )
}

private const val SITE_INFO =
    """{"query":{"general":{"wikiid":"testwiki","sitename":"Test Wiki","lang":"en",
    "server":"//test.example.org","articlepath":"/wiki/${'$'}1","mainpage":"Main Page",
    "generator":"MediaWiki 1.47.0"},"namespaces":{"0":{"id":0,"name":"","case":"first-letter"}},
    "interwikimap":[]}}"""

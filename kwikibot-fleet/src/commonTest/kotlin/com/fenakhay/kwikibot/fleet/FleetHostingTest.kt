package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.run.ActionOutcome
import com.fenakhay.kwikibot.bot.run.PlannedAction
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.StopReason
import com.fenakhay.kwikibot.bot.run.actionRun
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/**
 * What a host embedding a fleet sees: who asks, under which id a run is kept, and what the stop page said.
 */
class FleetHostingTest {

    private val accounts =
        Accounts(
            WikiConfig(
                userAgent = UserAgent("TestBot", "1.0", "https://example.org/TestBot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO),
                retry = RetryPolicy.NONE,
            ),
            credentials = { Credentials.Anonymous },
            clients = { config, login ->
                WikiClient(
                    config,
                    login,
                    engine =
                        MockEngine { request ->
                            val body =
                                request.body.toByteArray().decodeToString() + "&" + request.url.encodedQuery
                            respond(
                                if ("userinfo" in body) USERINFO else SITEINFO,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        },
                )
            },
        )

    private class SimpleBot(override val id: String, val work: suspend (RunContext) -> Unit = {}) : Bot {
        override val account: String? = null
        override val schedule: Schedule? = null
        override val description: String = "$id does things"

        override suspend fun run(context: RunContext) = work(context)
    }

    private fun TestScope.fleet(
        vararg bots: Bot,
        questions: suspend (String, Question) -> Boolean = { _, _ -> false },
    ): Pair<Fleet, CoroutineScope> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val endpoint = ApiEndpoint("en.wiktionary.org")
        return Fleet(bots.toList(), accounts, endpoint, StopPolicy.NONE, scope, null, questions) to scope
    }

    @Test
    fun `whoever answers a question is told which run asked and a bot alone names none`() = runTest {
        val asked = mutableListOf<Question>()
        val [fleet, scope] =
            fleet(
                SimpleBot("asker", work = { run -> run.ask(Question("Go on?")) }),
                questions = { _, question ->
                    asked += question
                    true
                },
            )

        val runId = fleet.start("asker")
        fleet.awaitIdle()

        asked.single().runId shouldBe runId
        asked.single().title shouldBe "Go on?"
        Question("Go on?").runId shouldBe null
        scope.cancel()
    }

    @Test
    fun `a run can be started under an id its host chose and the fleet's own ids pass it by`() = runTest {
        val [fleet, scope] = fleet(SimpleBot("a"))

        fleet.start("a", CommonOptions(), emptyList(), runId = 40) shouldBe 40
        assertFailsWith<IllegalArgumentException> {
                fleet.start("a", CommonOptions(), emptyList(), runId = 40)
            }
            .message shouldBe "run 40 already exists"
        fleet.start("a") shouldBe 41
        fleet.start("a", CommonOptions(), emptyList(), runId = 7) shouldBe 7
        fleet.start("a") shouldBe 42
        fleet.awaitIdle()

        fleet.runs.value.map { it.id } shouldBe listOf(40L, 41L, 7L, 42L)
        fleet.runs.value.all { it.status == RunStatus.DONE } shouldBe true
        scope.cancel()
    }

    @Test
    fun `a shared stop says what it read and when and why a read failed`() = runTest {
        var failing = false
        val time = TestTimeSource()
        val stop =
            SharedStop(
                {
                    if (failing) error("down")
                    "false"
                },
                timeSource = time,
            )

        stop.state.value shouldBe StopState()
        stop.mayContinue() shouldBe true
        val read = stop.state.value
        read.allowed shouldBe true
        read.readAt.shouldNotBeNull()
        read.lastError.shouldBeNull()

        failing = true
        time += 2.minutes
        stop.mayContinue() shouldBe true
        stop.state.value.allowed shouldBe true
        stop.state.value.readAt shouldBe read.readAt
        stop.state.value.lastError?.message shouldBe "down"
        stop.state.value.failedAt.shouldNotBeNull()

        failing = false
        time += 2.minutes
        stop.mayContinue() shouldBe true
        stop.state.value.lastError.shouldBeNull()
    }

    @Test
    fun `a run that hands on action outcomes is counted like one that edits`() = runTest {
        val wiki = FakeWiki(FakePageService("a" to "text", "b" to "text"))
        val [fleet, scope] =
            fleet(
                SimpleBot(
                    "purger",
                    work = { run ->
                        wiki.actionRun(StopPolicy.NONE) {
                            source(flowOf(wiki.ref("a"), wiki.ref("b")))
                            act { page -> if (page.title.text == "A") PlannedAction("purge") {} else null }
                            dryRun = false
                            onOutcome = run.actionOutcomes
                        }
                    },
                )
            )

        fleet.start("purger")
        fleet.awaitIdle()

        fleet.runs.value.single().let {
            it.seen shouldBe 2
            it.saved shouldBe 1
        }
        val recording = RecordingContext(wiki)
        recording.actionOutcomes(ActionOutcome.Skipped(wiki.ref("a"), "x"))
        recording.actions.single().ref shouldBe wiki.ref("a")
        scope.cancel()
    }

    @Test
    fun `an action not attempted counts as stopping early`() = runTest {
        val wiki = FakeWiki(FakePageService("a" to "text"))
        val [fleet, scope] =
            fleet(
                SimpleBot(
                    "purger",
                    work = { run ->
                        run.actionOutcomes(ActionOutcome.NotAttempted(wiki.ref("a"), StopReason.AUTH))
                    },
                )
            )

        fleet.start("purger")
        fleet.awaitIdle()

        fleet.runs.value.single().stoppedBecause.shouldNotBeNull() shouldContain "auth"
        scope.cancel()
    }

    @Test
    fun `a host that counts no actions takes them and does nothing`() {
        val wiki = FakeWiki(FakePageService("a" to "text"))
        val host =
            object : RunContext by RecordingContext(wiki) {
                override val actionOutcomes: (ActionOutcome) -> Unit
                    get() = super.actionOutcomes
            }

        host.actionOutcomes(ActionOutcome.Skipped(wiki.ref("a"), "x"))
    }

    private companion object {
        const val USERINFO =
            """{"query":{"userinfo":{"id":5,"name":"FleetBot","groups":["*","bot"],"rights":["read","bot"]}}}"""

        const val SITEINFO =
            """{"query":{"general":{"wikiid":"testwiki","sitename":"Test Wiki","lang":"en",
               "server":"//test.example.org","articlepath":"/wiki/$1","mainpage":"Main Page",
               "generator":"MediaWiki 1.47.0"},
               "namespaces":{"0":{"id":0,"name":"","case":"first-letter"}},
               "extensiontags":[]}}"""
    }
}

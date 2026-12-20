package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.NonInteractive
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.ScriptedPrompt
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/** The less travelled ways through a fleet: what it refuses, and what it does when nothing was said. */
class FleetCornersTest {

    private val config =
        BotConfig.parse(
            """
            [bot]
            name = "T"
            version = "1"
            contact = "https://example.org"
            """
                .trimIndent()
        )

    private class TimedBot(
        override val id: String,
        override val schedule: Schedule? = null,
        val work: suspend (RunContext) -> Unit = {},
    ) : Bot {
        override val account: String? = null
        override val description: String = id

        override suspend fun run(context: RunContext) = work(context)
    }

    private fun start(vararg arguments: String): BotStart =
        BotStart(
            FakeWiki(FakePageService("User:FakeBot/Stop" to "false")),
            CommonOptions(),
            arguments.toList(),
            config,
        )

    private fun TestScope.fleet(vararg bots: Bot, clock: Clock = Clock.System): Pair<Fleet, CoroutineScope> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val fleet =
            Fleet(bots.toList(), accountsOnMockWiki(), testEndpoint, StopPolicy.NONE, scope, clock = clock)
        return fleet to scope
    }

    /** Waits for what a mock wiki's opening has to finish on real threads, as well as for virtual time. */
    private suspend fun TestScope.eventually(condition: () -> Boolean) {
        repeat(4_000) {
            runCurrent()
            if (condition()) return
            withContext(Dispatchers.Default) { delay(1) }
        }
        error("it never happened")
    }

    @Test
    fun `cron given a day and a weekday fires on either and refuses a day before the first`() {
        Schedule.cron("0 12 15 * 5").next(Instant.parse("2026-11-14T00:00:00Z")) shouldBe
            Instant.parse("2026-11-15T12:00:00Z")

        assertFailsWith<IllegalArgumentException> { Schedule.cron("* * 0 * *") }.message!! shouldContain
            "outside"
    }

    @Test
    fun `run with no bot named is a bad command line`() = runTest {
        val out = mutableListOf<String>()

        start("run")
            .runCommand(listOf(TimedBot("a")), NonInteractive(), { out += it }, accountsOnMockWiki()) shouldBe
            2

        out.single() shouldContain "usage"
    }

    @Test
    fun `a question with a diff is asked under the diff and one without is asked alone`() = runTest {
        val asked = mutableListOf<String>()
        val prompt =
            object : Prompt by ScriptedPrompt(emptyList()) {
                override suspend fun confirm(question: String, default: Boolean): Boolean {
                    asked += question
                    return true
                }
            }
        val bots =
            listOf(
                TimedBot(
                    "a",
                    work = {
                        it.ask(Question("Go on?", "one page", "- old\n+ new"))
                        it.ask(Question("And now?"))
                    },
                )
            )

        start("run", "a").runCommand(bots, prompt, {}, accountsOnMockWiki()) shouldBe 0

        asked shouldBe listOf("- old\n+ new\n[a] Go on? one page", "[a] And now?")
    }

    @Test
    fun `a named account with nothing set for it in the environment is refused by name`() {
        assertFailsWith<IllegalStateException> { credentialsFor(config, "nonesuch") }.message!! shouldContain
            "KWIKIBOT_NONESUCH_PASSWORD"
    }

    @Test
    fun `accounts given no way to make a client still ask for the credentials first`() = runTest {
        val unmade =
            Accounts(
                WikiConfig(UserAgent("TestBot", "1.0", "https://example.org/TestBot")),
                credentials = { error("no credentials") },
            )

        assertFailsWith<IllegalStateException> { unmade.wiki(testEndpoint) }.message shouldBe "no credentials"
        unmade.close()
    }

    @Test
    fun `serve refuses to ask anything since nobody is at the terminal`() = runTest {
        val [fleet, scope] = fleet(TimedBot("a"))
        val asking = CommonOptions(save = true, ask = true)

        assertFailsWith<IllegalArgumentException> { fleet.serve(asking) }.message!! shouldContain "schedule"
        scope.cancel()
    }

    @Test
    fun `a schedule fires whatever another bot has waiting`() = runTest {
        val clock =
            object : Clock {
                override fun now(): Instant = Instant.fromEpochMilliseconds(testScheduler.currentTime)
            }
        val hold = CompletableDeferred<Unit>()
        var fired = 0
        val [fleet, scope] =
            fleet(
                TimedBot("timed", schedule = Schedule.every(10.minutes), work = { fired++ }),
                TimedBot("manual", work = { hold.await() }),
                clock = clock,
            )
        fleet.start("manual")
        fleet.start("manual")

        val serving = launch { fleet.serve() }
        runCurrent()
        advanceTimeBy(10.minutes)
        eventually { fired > 0 }

        hold.complete(Unit)
        serving.cancelAndJoin()
        scope.cancel()
    }

    @Test
    fun `a fleet with nobody to answer takes a question as a no`() = runTest {
        val answers = mutableListOf<Boolean>()
        val [fleet, scope] = fleet(TimedBot("a", work = { answers += it.ask(Question("Go on?")) }))

        fleet.start("a")
        fleet.awaitIdle()

        answers shouldBe listOf(false)
        scope.cancel()
    }
}

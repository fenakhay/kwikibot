package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.ActionRunBuilder
import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.bot.run.EditGuards
import com.fenakhay.kwikibot.bot.run.Progress
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.files.Path

/** What the common flags set on a run, an action run and a stop policy, and how a draft holds them. */
class CommonOptionsApplyTest {

    private val wiki = FakeWiki(FakePageService("User:Bot/Stop" to "false"))

    @Test
    fun `--ask has a person review each edit and --guard sets the run's guards`() {
        val builder = BotRunBuilder()

        CommonOptions(save = true, ask = true, guards = EditGuards.ALL).applyTo(builder, wiki)

        builder.review.shouldNotBeNull()
        builder.guards shouldBe EditGuards.ALL
    }

    @Test
    fun `an action run draws no progress under --no-progress and keeps one the bot set`() {
        val hidden = ActionRunBuilder()
        val own = Progress(total = 3, sink = Buffer())
        val kept = ActionRunBuilder().apply { progress = own }

        CommonOptions(progress = false).applyTo(hidden, wiki)
        CommonOptions().applyTo(kept, wiki)

        hidden.progress shouldBe null
        kept.progress shouldBeSameInstanceAs own
    }

    @Test
    fun `the stop policy is the stop page the flags name or else none`() = runTest {
        CommonOptions(stopPage = "User:Bot/Stop").stopPolicy(wiki).mayContinue() shouldBe true
        CommonOptions(save = true).stopPolicy(wiki) shouldBe StopPolicy.NONE
        CommonOptions().stopPolicy(wiki) shouldBe StopPolicy.NONE
    }

    @Test
    fun `a draft made from options holds every one of them and makes them again`() {
        val options =
            CommonOptions(
                save = true,
                limit = 3,
                diffLog = Path("diffs.txt"),
                skipLog = Path("skips.txt"),
                stopPage = "User:Bot/Stop",
                readDelay = 1.seconds,
                writeDelay = 2.seconds,
                httpConnections = 2,
                contact = "https://example.org/Bot",
                state = Path("state"),
                guards = EditGuards.ALL,
                stopOnMessage = true,
            )

        val draft = CommonOptionsDraft(options)

        listOf(
            draft.save,
            draft.diffLog,
            draft.skipLog,
            draft.stopPage,
            draft.readDelay,
            draft.writeDelay,
            draft.contact,
            draft.state,
            draft.guards,
            draft.stopOnMessage,
        ) shouldBe
            listOf(
                true,
                Path("diffs.txt"),
                Path("skips.txt"),
                "User:Bot/Stop",
                1.seconds,
                2.seconds,
                "https://example.org/Bot",
                Path("state"),
                EditGuards.ALL,
                true,
            )
        draft.problems().shouldBeEmpty()
        draft.toOptions() shouldBe options
    }

    @Test
    fun `a draft with no connections is a problem and one with some is not`() {
        val draft = CommonOptionsDraft().apply { httpConnections = 0 }

        draft.problems().single().option shouldBe CommonOption.HTTP_CONNECTIONS
        draft.httpConnections = 4
        draft.problems().shouldBeEmpty()
    }
}

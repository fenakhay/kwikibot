package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.bot.run.Edit
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.Progress
import com.fenakhay.kwikibot.bot.run.ReportFormat
import com.fenakhay.kwikibot.bot.run.RunState
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.botRun
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeUserService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

class CommonOptionsTest {

    @Test
    fun `the common flags are read and everything else is handed back in order`() {
        val [options, rest] =
            CommonOptions.parse(
                listOf(
                        "--save",
                        "--lang",
                        "ar",
                        "--limit=10",
                        "--read-delay",
                        "50ms",
                        "pages.txt",
                        "--resume",
                    )
                    .plus(listOf("--state", "run"))
            )

        options.save shouldBe true
        options.limit shouldBe 10
        options.readDelay shouldBe 50.milliseconds
        options.state shouldBe Path("run")
        options.resume shouldBe true
        rest shouldBe listOf("--lang", "ar", "pages.txt")
    }

    @Test
    fun `everything after a double dash is the bot's own`() {
        val [options, rest] = CommonOptions.parse(arrayOf("--save", "--", "--limit", "3"))

        options.limit shouldBe null
        rest shouldBe listOf("--limit", "3")
    }

    @Test
    fun `a bad or missing value names the flag`() {
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--limit", "many")) }
            .message
            .shouldNotBeNull() shouldContain "--limit"
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--write-delay", "soon")) }
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--stop-page")) }
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--resume")) }
    }

    @Test
    fun `a number that is not positive names the flag`() {
        listOf("--limit" to "0", "--limit" to "-3", "--http-connections" to "0", "--http-connections" to "x")
            .forEach { [flag, value] ->
                assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf(flag, value)) }
                    .message shouldBe "$flag needs a positive number, not '$value'"
            }
    }

    @Test
    fun `the client takes its pace connections and contact from the flags`() {
        val base = WikiConfig(UserAgent("Bot", "1.0", "https://example.org/old"))
        val [options, _] =
            CommonOptions.parse(
                listOf("--write-delay", "2s", "--http-connections", "8", "--contact", "me@example.org")
            )

        val config = options.applyTo(base)

        config.throttle.write shouldBe 2.seconds
        config.throttle.read shouldBe base.throttle.read
        config.http.maxConcurrentRequests shouldBe 8
        config.userAgent.contact shouldBe "me@example.org"
        CommonOptions().applyTo(base) shouldBe base
    }

    @Test
    fun `a run takes whether it saves and how far it goes and what stops it and where it records`() {
        val directory = temporaryDirectory("kwikibot-options")
        val wiki = FakeWiki(FakePageService("User:Bot/Stop" to "false"))
        val [options, _] =
            CommonOptions.parse(
                listOf("--save", "--limit", "5", "--stop-page", "User:Bot/Stop", "--state", "$directory")
            )
        val builder = BotRunBuilder()

        options.applyTo(builder, wiki)

        builder.dryRun shouldBe false
        builder.limit shouldBe 5
        builder.state.shouldNotBeNull().close()
        builder.resume shouldBe false
    }

    @Test
    fun `a run shows its progress unless --no-progress says not to and keeps one the bot set`() {
        val wiki = FakeWiki(FakePageService())
        val shown = BotRunBuilder()
        val hidden = BotRunBuilder()
        val own = Progress(total = 3, sink = Buffer())
        val kept = BotRunBuilder().apply { progress = own }

        CommonOptions().applyTo(shown, wiki)
        CommonOptions.parse(listOf("--no-progress")).first.applyTo(hidden, wiki)
        CommonOptions().applyTo(kept, wiki)

        shown.progress.shouldNotBeNull().automatic shouldBe true
        hidden.progress shouldBe null
        kept.progress shouldBe own
        CommonOptions.parse(listOf("--no-progress", "--save")).first shouldBe
            CommonOptions(save = true, progress = false)
        CommonOptions.usage shouldContain "--no-progress"
    }

    @Test
    fun `a stop page joins the stop policy a run already has rather than replacing it`() = runTest {
        val wiki = FakeWiki(FakePageService("User:Bot/Stop" to "false"))
        val [options, _] = CommonOptions.parse(listOf("--stop-page", "User:Bot/Stop"))
        val stopped = BotRunBuilder().apply { stopPolicy = StopPolicy { false } }
        val going = BotRunBuilder()

        options.applyTo(stopped, wiki)
        options.applyTo(going, wiki)

        stopped.stopPolicy.mayContinue() shouldBe false
        going.stopPolicy.mayContinue() shouldBe true
    }

    @Test
    fun `a talk page message stops a run beside its stop page and the stop it already has`() = runTest {
        val users = FakeUserService()
        val wiki = FakeWiki(FakePageService("User:Bot/Stop" to "false"), users = users)
        val [options, _] = CommonOptions.parse(listOf("--stop-on-message", "--stop-page", "User:Bot/Stop"))
        val builder = BotRunBuilder()

        options.applyTo(builder, wiki)

        options.stopOnMessage shouldBe true
        builder.stopPolicy.mayContinue() shouldBe true
        options.stopPolicy(wiki).mayContinue() shouldBe true
        users.newMessages = true
        builder.stopPolicy.mayContinue() shouldBe false
        options.stopPolicy(wiki).mayContinue() shouldBe false
        CommonOptions.parse(listOf("--stop-on-message")).first.stopPolicy(wiki).mayContinue() shouldBe false
    }

    @Test
    fun `pages are left alone for their last edit as the flags say and the editors add up`() {
        val [options, rest] =
            CommonOptions.parse(
                listOf(
                    "--skip-edited-within",
                    "2h",
                    "--skip-last-editor=OtherBot",
                    "--skip-last-editor",
                    "Me",
                    "x",
                )
            )
        val builder = BotRunBuilder().apply { skipLastEditedBy = setOf("Mine") }

        options.applyTo(builder, FakeWiki())

        rest shouldBe listOf("x")
        options.skipEditedWithin shouldBe 2.hours
        options.skipLastEditors shouldBe setOf("OtherBot", "Me")
        builder.skipEditedWithin shouldBe 2.hours
        builder.skipLastEditedBy shouldBe setOf("Mine", "OtherBot", "Me")
        assertFailsWith<IllegalArgumentException> {
                CommonOptions.parse(listOf("--skip-edited-within", "0s"))
            }
            .message
            .shouldNotBeNull() shouldContain "--skip-edited-within"
    }

    @Test
    fun `a run the flags say nothing about is left as it was except that it does not save`() {
        val builder = BotRunBuilder().apply { dryRun = false }

        CommonOptions().applyTo(builder, FakeWiki())

        builder.dryRun shouldBe true
        builder.limit shouldBe null
        builder.stopPolicy shouldBe StopPolicy.NONE
        builder.state shouldBe null
    }

    @Test
    fun `a diff log alone gets the diffs and nothing is written for skips`() {
        val directory = temporaryDirectory("kwikibot-options")
        val wiki = FakeWiki(FakePageService("a" to "x"))
        val diffs = Path(directory, "diffs.txt")

        CommonOptions(diffLog = diffs).runLog(wiki).let { log ->
            log.record(PageOutcome.Pending(wiki.ref("a"), Edit("y", "s"), "x"))
            log.record(PageOutcome.Skipped(wiki.ref("a"), "nothing to do"))
        }

        diffs.readText() shouldContain "+y"
        SystemFileSystem.list(directory).map { it.name } shouldBe listOf("diffs.txt")
    }

    @Test
    fun `the log writes to the files the flags name`() {
        val directory = temporaryDirectory("kwikibot-options")
        val wiki = FakeWiki(FakePageService("a" to "x"))
        val skips = Path(directory, "logs", "skips.jsonl")
        val options = CommonOptions(skipLog = skips)

        options.runLog(wiki).record(PageOutcome.Skipped(wiki.ref("a"), "nothing to do"))

        skips.readText() shouldContain "nothing to do"
    }

    @Test
    fun `a trial is read wherever it comes and needs saving and a limit`() {
        CommonOptions.parse(listOf("--trial", "--limit", "50", "--save")).first shouldBe
            CommonOptions(save = true, limit = 50, trial = true)

        listOf(listOf("--trial"), listOf("--trial", "--save"), listOf("--trial", "--limit", "50")).forEach {
            assertFailsWith<IllegalArgumentException> { CommonOptions.parse(it) }.message shouldBe
                "--trial needs --save and --limit, how many pages to try"
        }
    }

    @Test
    fun `retrying failures and a state version are read wherever they come and need a state`() {
        CommonOptions.parse(listOf("--retry-failures", "--state-version=2", "--state", "run")).first shouldBe
            CommonOptions(state = Path("run"), stateVersion = "2", retryFailures = true)
        CommonOptions.parse(listOf("--state-version", "3", "--state=run")).first.stateVersion shouldBe "3"

        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--retry-failures")) }
            .message shouldBe "--retry-failures needs --state, the directory whose failures to retry"
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--state-version", "1")) }
            .message shouldBe "--state-version needs --state, the directory it is for"
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--state-version")) }
            .message shouldBe "--state-version needs a value"
    }

    @Test
    fun `a run is told to retry failures under the state version the flags give`() = runTest {
        val directory = temporaryDirectory("kwikibot-options")
        RunState(directory, "1").close()
        val [options, _] =
            CommonOptions.parse(listOf("--state", "$directory", "--state-version", "2", "--retry-failures"))
        val builder = BotRunBuilder()

        options.applyTo(builder, FakeWiki())

        builder.retryFailures shouldBe true
        builder.state.shouldNotBeNull().close()
        SystemFileSystem.exists(Path(directory, "previous-1-1")) shouldBe true
    }

    @Test
    fun `a report takes its format from its flag or else from the name of its file`() {
        CommonOptions.parse(listOf("--report", "trial.wiki")).first shouldBe
            CommonOptions(report = Path("trial.wiki"))
        CommonOptions.parse(listOf("--report-format=HTML", "--report", "trial.log")).first shouldBe
            CommonOptions(report = Path("trial.log"), reportFormat = ReportFormat.HTML)
        CommonOptions.parse(listOf("--report=trial.md", "--report-format", "wikitext"))
            .first
            .reportFormat shouldBe ReportFormat.WIKITEXT
    }

    @Test
    fun `a report whose format cannot be told or a format with no report is refused`() {
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--report", "trial.log")) }
            .message shouldBe
            "--report needs a name ending in .wiki, .txt, .md, .html or .htm, or --report-format to say " +
                "which format to write"
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--report-format", "html")) }
            .message shouldBe "--report-format needs --report, the file to write"
        assertFailsWith<IllegalArgumentException> {
                CommonOptions.parse(listOf("--report", "a.md", "--report-format", "pdf"))
            }
            .message shouldBe "--report-format needs wikitext, markdown or html, not 'pdf'"
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--report")) }.message shouldBe
            "--report needs a value"
    }

    @Test
    fun `a run told to report writes its report when it finishes beside the bot's own handlers`() = runTest {
        val directory = temporaryDirectory("kwikibot-options")
        val wiki = FakeWiki(FakePageService("Volcano" to "lava", "Etna" to "ash"))
        val file = Path(directory, "reports", "trial.md")
        val [options, _] = CommonOptions.parse(listOf("--report", "$file", "--limit", "5"))
        val heard = mutableListOf<String>()
        var finished = 0

        val report =
            wiki.botRun(StopPolicy.NONE) {
                options.applyTo(this, wiki)
                source(flowOf(wiki.ref("Volcano"), wiki.ref("Etna"), wiki.ref("Template:l")))
                transform { page -> if (page.text == "ash") skip("no lava") else Edit("lava\nrock", "rock") }
                onOutcome = { heard += it.ref.title.toString() }
                onFinished = { finished++ }
            }

        report.pending shouldBe 1
        heard.sorted() shouldBe listOf("Etna", "Template:L", "Volcano")
        finished shouldBe 1
        val text = file.readText()
        text shouldContain "| 3 | 0 | 1 | 2 | 0 | 0 |"
        text shouldContain "| Volcano | would change | rock | — |"
        text shouldContain "+rock"
        text shouldContain "- Etna: no lava"
        text shouldContain "- Template:L: page does not exist"
    }

    @Test
    fun `a report is written in the format its flag names whatever the name of its file`() = runTest {
        val file = Path(temporaryDirectory("kwikibot-options"), "trial.md")
        val wiki = FakeWiki(FakePageService("Volcano" to "lava"))
        val [options, _] = CommonOptions.parse(listOf("--report", "$file", "--report-format", "html"))

        wiki.botRun(StopPolicy.NONE) {
            options.applyTo(this, wiki)
            source(flowOf(wiki.ref("Volcano")))
            transform { Edit("rock", "rock") }
        }

        file.readText() shouldContain "<!DOCTYPE html>"
    }

    @Test
    fun `a run the flags give no report to has none`() {
        val builder = BotRunBuilder()

        CommonOptions(state = null).applyTo(builder, FakeWiki())

        builder.flagReport shouldBe null
    }

    @Test
    fun `the usage names every flag`() {
        listOf(
                "--save",
                "--limit",
                "--diff-log",
                "--skip-log",
                "--stop-page",
                "--resume",
                "--state",
                "--trial",
                "--retry-failures",
                "--state-version",
                "--report",
                "--report-format",
                "--stop-on-message",
                "--skip-edited-within",
                "--skip-last-editor",
            )
            .forEach {
                CommonOptions.usage shouldContain it
            }
    }
}

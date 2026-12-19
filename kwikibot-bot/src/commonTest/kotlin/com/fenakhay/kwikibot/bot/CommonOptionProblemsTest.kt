package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.EditGuards
import com.fenakhay.kwikibot.bot.run.ReportFormat
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.io.files.Path

/** Options being filled in, checked without throwing and in words a form can show. */
class CommonOptionProblemsTest {

    @Test
    fun `a draft says which option needs which`() {
        val draft =
            CommonOptionsDraft().apply {
                resume = true
                trial = true
                ask = true
            }

        draft.problems().map { it.option } shouldBe
            listOf(CommonOption.RESUME, CommonOption.TRIAL, CommonOption.ASK)
        draft.problems().map { it.needs } shouldBe
            listOf(
                setOf(CommonOption.STATE),
                setOf(CommonOption.SAVE, CommonOption.LIMIT),
                setOf(CommonOption.SAVE),
            )
        draft.problems().map { it.kind }.toSet() shouldBe setOf(OptionProblem.Kind.NEEDS_ANOTHER)
        draft.problems().first().toString() shouldBe
            "RESUME (NEEDS_ANOTHER): Resuming needs a state directory to resume from."
        CommonOption.TRIAL.flag shouldBe "--trial"
    }

    @Test
    fun `every problem is said without naming a flag`() {
        val draft =
            CommonOptionsDraft().apply {
                resume = true
                retryFailures = true
                stateVersion = "2"
                trial = true
                ask = true
                skipEditedWithin = Duration.ZERO
                reportFormat = ReportFormat.HTML
                limit = 0
                httpConnections = -1
            }

        draft.problems().size shouldBe 9
        draft.problems().forEach { it.message shouldNotContain "--" }
        CommonOptionsDraft().apply { report = Path("report.pdf") }.problems().single().option shouldBe
            CommonOption.REPORT
    }

    @Test
    fun `a draft with no problems becomes the options and options become a draft`() {
        val options =
            CommonOptions(
                save = true,
                limit = 5,
                diffLog = Path("diff.log"),
                state = Path("state"),
                resume = true,
                trial = true,
                stateVersion = "2",
                report = Path("run.md"),
                ask = true,
                guards = EditGuards.ALL,
                progress = false,
                stopOnMessage = true,
                skipEditedWithin = 1.hours,
                skipLastEditors = setOf("A"),
                readDelay = 1.seconds,
            )

        val draft = CommonOptionsDraft(options)

        draft.problems() shouldBe emptyList()
        draft.toOptions() shouldBe options
    }

    @Test
    fun `the constructor still refuses with the messages it had`() {
        fun refusal(build: () -> CommonOptions) =
            assertFailsWith<IllegalArgumentException> { build() }.message

        refusal { CommonOptions(resume = true) } shouldBe
            "--resume needs --state, the directory to resume from"
        refusal { CommonOptions(retryFailures = true) } shouldBe
            "--retry-failures needs --state, the directory whose failures to retry"
        refusal { CommonOptions(stateVersion = "2") } shouldBe
            "--state-version needs --state, the directory it is for"
        refusal { CommonOptions(trial = true, save = true) } shouldBe
            "--trial needs --save and --limit, how many pages to try"
        refusal { CommonOptions(ask = true) } shouldBe
            "--ask needs --save; a dry run saves nothing to ask about"
        refusal { CommonOptions(skipEditedWithin = Duration.ZERO) } shouldBe
            "--skip-edited-within needs a time longer than zero"
        refusal { CommonOptions(reportFormat = ReportFormat.HTML) } shouldBe
            "--report-format needs --report, the file to write"
        refusal { CommonOptions(report = Path("run.pdf")) } shouldBe
            "--report needs a name ending in .wiki, .txt, .md, .html or .htm, or --report-format to say " +
                "which format to write"
        CommonOptions(limit = 0).limit shouldBe 0
        refusal { CommonOptionsDraft().apply { ask = true }.toOptions() } shouldBe
            "--ask needs --save; a dry run saves nothing to ask about"
    }
}

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.coroutines.await
import kotlinx.coroutines.test.runTest

class RunReportsTest {

    private val login = BotPassword("TestBot", "task", "secret")
    private val pages = mapOf("Volcano" to "ash\n", "Etna" to "lava\n")

    private val transform: (Page) -> Any? = { page ->
        if (page.title == "Etna") skipPage("not | this one")
        else optionsOf<PageEdit>("text" to "tephra\n", "summary" to "naming it")
    }

    private suspend fun run(wiki: Wiki, vararg more: Pair<String, Any?>): BotReport =
        wiki
            .botRun(
                optionsOf(
                    "source" to pageSourceOfTitles(arrayOf("Volcano", "Etna", "Nope")),
                    "transform" to transform,
                    *more,
                )
            )
            .await()

    @Test
    fun `a report takes a run's outcomes and its counts in the format asked for`() = runTest {
        val wiki = MockWiki(pages).open(login)
        val report =
            createRunReport(
                optionsOf(
                    "format" to "markdown",
                    "maxDiffs" to 0,
                    "context" to 0,
                    "title" to "Trial",
                    "namespaces" to wiki.namespaces,
                )
            )

        run(wiki, "onOutcome" to report::record, "onFinished" to report::finish)

        val text = report.text()
        text shouldStartWith "# Trial\n"
        text shouldContain "| 3 | 0 | 1 | 2 | 0 | 0 |"
        text shouldContain "| Volcano | would change | naming it | — |"
        text shouldContain "1 more page changed, not shown here:"
        text shouldContain "- Etna: not \\| this one"
        createRunReport(optionsOf("format" to "html")).text() shouldContain "<meta charset=\"utf-8\">"
        createRunReport(optionsOf("format" to "wikitext")).text() shouldStartWith
            "== <nowiki>Run report</nowiki> =="
        wiki.close()
    }

    @Test
    fun `a report takes from the finished run what its outcomes do not say`() = runTest {
        val wiki = MockWiki(pages).open(login)
        val report = createRunReport(optionsOf("format" to "markdown"))

        run(
            wiki,
            "dryRun" to false,
            "stopPolicy" to wiki.stopPage("Absent"),
            "onOutcome" to report::record,
            "onFinished" to report::finish,
        )

        report.text() shouldContain "\nThe run stopped early: policy.\n"
        wiki.close()
    }

    @Test
    fun `a report with no format there is or a limit below none is refused`() {
        shouldThrow<IllegalArgumentException> { createRunReport(optionsOf("format" to "pdf")) }
            .message shouldBe "format cannot be 'pdf': it is one of 'wikitext', 'markdown', 'html'"
        shouldThrow<IllegalArgumentException> {
            createRunReport(optionsOf("format" to "html", "maxDiffs" to -1))
        }
    }

    @Test
    fun `a report is written to a file in Node and refused in a browser`() = runTest {
        val report = createRunReport(optionsOf("format" to "wikitext"))
        if (!hasFileSystem()) {
            shouldThrow<IllegalStateException> { report.write("r.wiki") }.message.orEmpty() shouldContain
                "Node only"
            return@runTest
        }
        val file = temporaryPath("report.wiki")
        removeTemporary(file)

        report.write(file)

        readTemporary(file) shouldBe report.text()
        removeTemporary(file)
    }

    @Test
    fun `the common flags write a report when the run finishes`() = runTest {
        if (!hasFileSystem()) return@runTest
        val parsed = parseCommonOptions(arrayOf("--report-format", "html", "--report", "trial.log"))
        parsed.options.report shouldBe "trial.log"
        parsed.options.reportFormat shouldBe "html".unsafeCast<ReportFormat>()
        val made = createCommonOptions(optionsOf("report" to "trial.md"))
        made.report shouldBe "trial.md"
        made.reportFormat shouldBe null
        createCommonOptions(optionsOf("report" to "t.log", "reportFormat" to "markdown"))
            .reportFormat shouldBe "markdown".unsafeCast<ReportFormat>()
        shouldThrow<IllegalArgumentException> { createCommonOptions(optionsOf("report" to "trial.log")) }
        shouldThrow<IllegalArgumentException> { createCommonOptions(optionsOf("reportFormat" to "html")) }

        val wiki = MockWiki(pages).open(login)
        val file = temporaryPath("common-report.md")
        removeTemporary(file)

        run(wiki, "common" to createCommonOptions(optionsOf("report" to file)))

        readTemporary(file) shouldContain "| Volcano | would change | naming it | — |"
        removeTemporary(file)
        wiki.close()
    }
}

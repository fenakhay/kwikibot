package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.Choice
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.ScriptedPrompt
import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest

/** Asking about each edit before it is saved, as `--ask` does. */
class BotRunReviewTest {

    private val pages = FakePageService("a" to "one", "b" to "two", "c" to "three", "d" to "four")

    /** A prompt that answers as [answers] says and keeps the questions it was asked. */
    private class Answering(answers: List<String>) : Prompt by ScriptedPrompt(answers) {
        private val scripted = ScriptedPrompt(answers)
        val questions = mutableListOf<String>()

        override suspend fun choose(question: String, choices: List<Choice<String>>): String {
            questions += question
            return scripted.choose(question, choices)
        }
    }

    private suspend fun run(
        prompt: Prompt,
        vararg titles: String,
        dryRun: Boolean = false,
        editor: TextEditor? = null,
        guarded: Boolean = false,
    ) =
        botRun(pages, StopPolicy.NONE, null) {
            source(titles.map { pages.ref(it) }.asFlow())
            transform { Edit(it.text + " more", "adding more") }
            review = AskEachEdit(prompt, editor = editor)::review
            if (guarded) guards = EditGuards.ALL
            this.dryRun = dryRun
            readConcurrency = 1
        }

    @Test
    fun `yes saves no skips and each question shows the diff and the summary`() = runTest {
        val prompt = Answering(listOf("y", "n"))

        val report = run(prompt, "a", "b")

        report.saved shouldBe 1
        report.skipped shouldBe 1
        pages.text("a") shouldBe "one more"
        pages.text("b") shouldBe "two"
        prompt.questions.first() shouldContain "+one more"
        prompt.questions.first() shouldContain ": adding more"
    }

    @Test
    fun `all saves the rest without asking and quit stops the run`() = runTest {
        val all = Answering(listOf("n", "a"))
        run(all, "a", "b", "c").saved shouldBe 2
        all.questions.size shouldBe 2

        val quit = Answering(listOf("y", "q"))
        val report = run(quit, "d", "a", "b")
        report.saved shouldBe 1
        report.stopped shouldBe true
        report.stopReason shouldBe StopReason.POLICY
        quit.questions.size shouldBe 2
    }

    @Test
    fun `no answer stops the run and a dry run asks nothing`() = runTest {
        val silent = Answering(emptyList())
        run(silent, "a").stopReason shouldBe StopReason.POLICY
        pages.text("a") shouldBe "one"

        val dry = Answering(emptyList())
        run(dry, "a", dryRun = true).pending shouldBe 1
        dry.questions.size shouldBe 0
    }

    @Test
    fun `ask is a common flag that needs save`() {
        CommonOptions.parse(listOf("--ask", "--save")).first.ask shouldBe true
        assertFailsWith<IllegalArgumentException> { CommonOptions.parse(listOf("--ask")) }
    }

    @Test
    fun `edit opens the text in the editor and asks again about the edit as changed`() = runTest {
        val prompt = Answering(listOf("e", "y"))
        val editor = TextEditor { "$it, changed" }

        run(prompt, "a", editor = editor).saved shouldBe 1

        pages.text("a") shouldBe "one more, changed"
        prompt.questions.size shouldBe 2
        prompt.questions.last() shouldContain "+one more, changed"
    }

    @Test
    fun `an editor that fails leaves the edit as it was and no editor offers no edit`() = runTest {
        run(Answering(listOf("e", "y")), "b", editor = { null }).saved shouldBe 1
        pages.text("b") shouldBe "two more"

        val offered = mutableListOf<Char>()
        val keys =
            object : Prompt by ScriptedPrompt(listOf("n")) {
                override suspend fun choose(question: String, choices: List<Choice<String>>): String {
                    offered += choices.map { it.key }
                    return "skip"
                }
            }
        run(keys, "c").skipped shouldBe 1
        offered shouldBe listOf('q', 'y', 'n', 'a')
    }

    @Test
    fun `an edit changed on review passes the guards again`() = runTest {
        val report = run(Answering(listOf("e", "y")), "d", editor = { "" }, guarded = true)

        report.failed shouldBe 1
        pages.text("d") shouldBe "four"
        EditDecision.Changed(Edit("x", "y")) shouldBe EditDecision.Changed(Edit("x", "y"))
        EditDecision.Changed(Edit("x", "y")).toString() shouldContain "Changed("
    }

    @Test
    fun `a section edit is shown as the section it becomes`() = runTest {
        val prompt = Answering(listOf("n"))

        botRun(pages, StopPolicy.NONE, null) {
            source(listOf(pages.ref("a")).asFlow())
            transform { Edit("new text", "section edit", section = "2") }
            review = AskEachEdit(prompt, editor = null)::review
            dryRun = false
        }

        prompt.questions.single() shouldContain "section 2 of a becomes:\nnew text"
    }
}

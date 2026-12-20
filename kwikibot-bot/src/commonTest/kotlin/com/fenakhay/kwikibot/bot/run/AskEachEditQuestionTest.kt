package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.Choice
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.ScriptedPrompt
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageContent
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** What `--ask` shows of a section edit, and how a changed edit is told apart. */
class AskEachEditQuestionTest {

    private val content = PageContent(page("Etna"), RevisionId(1), "lava")

    /** Asks with [edit] and gives the question it was asked. */
    private suspend fun questionFor(edit: Edit): String {
        val scripted = ScriptedPrompt(listOf("y"))
        var asked = ""
        val prompt =
            object : Prompt by scripted {
                override suspend fun choose(question: String, choices: List<Choice<String>>): String {
                    asked = question
                    return scripted.choose(question, choices)
                }
            }
        AskEachEdit(prompt, editor = null).review(content, edit) shouldBe EditDecision.Save
        return asked
    }

    @Test
    fun `a new section is shown under its heading or as a section and an old one by its number`() = runTest {
        questionFor(Edit("a note", "Note", section = "new", sectionTitle = "Notes")) shouldStartWith
            "a new section of Etna, Notes, says:\na note"
        questionFor(Edit("a note", "Note", section = "new")) shouldStartWith
            "section new of Etna becomes:\na note"
        questionFor(Edit("== Ash ==", "Ash", section = "2")) shouldStartWith
            "section 2 of Etna becomes:\n== Ash =="
    }

    @Test
    fun `two changed edits are the same when their edits are`() {
        val edit = Edit("lava", "s")

        EditDecision.Changed(edit) shouldBe EditDecision.Changed(edit.copy())
        EditDecision.Changed(edit).hashCode() shouldBe EditDecision.Changed(edit.copy()).hashCode()
        EditDecision.Changed(edit).toString() shouldBe "Changed(edit=$edit)"
    }
}

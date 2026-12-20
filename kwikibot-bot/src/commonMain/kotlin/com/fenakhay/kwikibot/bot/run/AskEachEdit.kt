package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.Choice
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.TerminalPrompt
import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.title.NamespaceMap

/**
 * Shows each edit's diff and asks whether to save it, as `--ask` does: `y` saves it, `n` leaves the page, `a`
 * saves it and every edit after it without asking again, `e` opens it in [editor] to change before asking
 * again, and `q` stops the run.
 *
 * An answer that cannot be read, as when standard input is closed, stops the run, so a bot that lost its
 * terminal does not go on saving or skip through every page.
 *
 * ```
 * wiki.botRun(options.stopPolicy(wiki)) {
 *     review = AskEachEdit(namespaces = wiki.namespaces)::review
 *     …
 * }
 * ```
 *
 * @param prompt where the question is asked.
 * @param namespaces how to write the page's title.
 * @param editor where `e` opens the edit's text, or `null` to offer no `e`; [TextEditor.system] by default.
 */
public class AskEachEdit(
    private val prompt: Prompt = TerminalPrompt(),
    private val namespaces: NamespaceMap = NamespaceMap.CANONICAL,
    private val editor: TextEditor? = TextEditor.system(),
) {
    private var all = false

    /** Asks about [edit] to [content], unless an earlier answer was `a`. */
    public suspend fun review(content: PageContent, edit: Edit): EditDecision {
        if (all) return EditDecision.Save
        var current = edit
        while (true) {
            val answer = prompt.choose(question(content, current), if (editor == null) CHOICES else EDITING)
            if (answer == ALL) all = true
            val decision =
                when (answer) {
                    SAVE,
                    ALL -> if (current === edit) EditDecision.Save else EditDecision.Changed(current)
                    SKIP -> EditDecision.Skip
                    EDIT -> null
                    else -> EditDecision.Stop
                }
            if (decision != null) return decision
            val text = editor!!.edit(current.text)
            if (text != null) current = current.copy(text = text)
        }
    }

    private fun question(content: PageContent, edit: Edit): String {
        val title = namespaces.format(content.title)
        val change =
            when (val section = edit.section) {
                null -> Diffs.unified(content.text, edit.text, title)
                "new" if edit.sectionTitle != null ->
                    "a new section of $title, ${edit.sectionTitle}, says:\n${edit.text}"
                else -> "section $section of $title becomes:\n${edit.text}"
            }
        return "$change\n\n$title: ${edit.summary}\nSave this edit?"
    }

    private companion object {
        const val SAVE = "save"
        const val SKIP = "skip"
        const val ALL = "all"
        const val QUIT = "quit"
        const val EDIT = "edit"

        private val CHOICES: List<Choice<String>> =
            listOf(
                Choice('q', "quit", QUIT),
                Choice('y', "save", SAVE),
                Choice('n', "skip", SKIP),
                Choice('a', "save this and the rest", ALL),
            )

        private val EDITING: List<Choice<String>> = CHOICES + Choice('e', "edit", EDIT)
    }
}

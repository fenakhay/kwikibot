package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.Choice
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.TerminalPrompt
import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.title.NamespaceMap

/** What a person reviewing an edit decided, as [BotRunBuilder.review] answers. */
public enum class EditDecision {
    /** Save the edit. */
    SAVE,

    /** Leave the page as it is and go on to the next. */
    SKIP,

    /** Save nothing more: the run stops, with [StopReason.POLICY]. */
    STOP,
}

/**
 * Shows each edit's diff and asks whether to save it, as `--ask` does: `y` saves it, `n` leaves the page, `a`
 * saves it and every edit after it without asking again, and `q` stops the run.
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
 */
public class AskEachEdit(
    private val prompt: Prompt = TerminalPrompt(),
    private val namespaces: NamespaceMap = NamespaceMap.CANONICAL,
) {
    private var all = false

    /** Asks about [edit] to [content], unless an earlier answer was `a`. */
    public suspend fun review(content: PageContent, edit: Edit): EditDecision {
        if (all) return EditDecision.SAVE
        val title = namespaces.format(content.title)
        val change =
            when (val section = edit.section) {
                null -> Diffs.unified(content.text, edit.text, title)
                else -> "section $section of $title becomes:\n${edit.text}"
            }
        val question = "$change\n\n$title: ${edit.summary}\nSave this edit?"
        val answer = prompt.choose(question, CHOICES)
        if (answer == ALL) all = true
        return when (answer) {
            SAVE,
            ALL -> EditDecision.SAVE
            SKIP -> EditDecision.SKIP
            else -> EditDecision.STOP
        }
    }

    private companion object {
        const val SAVE = "save"
        const val SKIP = "skip"
        const val ALL = "all"
        const val QUIT = "quit"

        val CHOICES: List<Choice<String>> =
            listOf(
                Choice('q', "quit", QUIT),
                Choice('y', "save", SAVE),
                Choice('n', "skip", SKIP),
                Choice('a', "save this and the rest", ALL),
            )
    }
}

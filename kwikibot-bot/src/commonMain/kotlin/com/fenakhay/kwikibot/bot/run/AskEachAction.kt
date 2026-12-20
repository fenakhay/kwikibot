package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.Choice
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.TerminalPrompt
import com.fenakhay.kwikibot.model.page.PageRef

/**
 * Asks before each action of an [actionRun], as `--ask` does: `y` does it, `n` leaves the page, `a` does it
 * and every action after it without asking again, and `q` stops the run.
 *
 * ```
 * wiki.actionRun(options.stopPolicy(wiki)) {
 *     review = AskEachAction()::review
 *     …
 * }
 * ```
 *
 * @param prompt where the question is asked.
 */
public class AskEachAction(private val prompt: Prompt = TerminalPrompt()) {
    private var all = false

    /**
     * Asks about [action], unless an earlier answer was `a`. It takes the [page] too, so it fits
     * [ActionRunBuilder.review] as `::review`; the action's description already names the page.
     */
    @Suppress("UnusedParameter")
    public suspend fun review(page: PageRef, action: PlannedAction): ActionDecision {
        if (all) return ActionDecision.PERFORM
        val answer = prompt.choose("${action.description}?", CHOICES)
        if (answer == ALL) all = true
        return when (answer) {
            PERFORM,
            ALL -> ActionDecision.PERFORM
            SKIP -> ActionDecision.SKIP
            else -> ActionDecision.STOP
        }
    }

    private companion object {
        const val PERFORM = "save"
        const val SKIP = "skip"
        const val ALL = "all"
        const val QUIT = "quit"

        private val CHOICES: List<Choice<String>> =
            listOf(
                Choice('q', "quit", QUIT),
                Choice('y', "do it", PERFORM),
                Choice('n', "skip", SKIP),
                Choice('a', "do this and the rest", ALL),
            )
    }
}

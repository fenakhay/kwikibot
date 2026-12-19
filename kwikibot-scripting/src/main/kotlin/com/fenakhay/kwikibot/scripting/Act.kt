package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.TerminalPrompt
import com.fenakhay.kwikibot.bot.run.ActionOutcome
import com.fenakhay.kwikibot.bot.run.AskEachAction
import com.fenakhay.kwikibot.bot.run.BotReport
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.PlannedAction
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.actionRun
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.net.displayable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.take

/** Thrown by [ActionScope.skip]. */
internal class ActionSkipped(val reason: String) : Exception(reason)

/**
 * Works through [pages] making the [PageAction] [plan] gives for each, with the common flags: what [sweep] is
 * to edits, for the changes that are not edits.
 *
 * Without `--save` nothing is changed: each action is listed as `would delete Sandbox`. With it, the stop
 * policy `--stop-page` names is asked before anything is read and again before each action, failing closed,
 * and `--ask` asks about each action first. `--limit` caps the pages taken from the source. A page [plan]
 * gives `null` for, or [ActionScope.skip]s, is left alone. A [WikiError], [IllegalArgumentException] or
 * [IllegalStateException] fails the page alone, unless it says the account was refused or the wiki is
 * read-only, which stops the run. The run's report is printed as [sweep]'s is, and what each page came to on
 * a line of its own, escaped as [displayable] escapes it.
 *
 * `--state`, `--report`, `--diff-log`, `--guard` and the progress line are for edits, and are not used here.
 * A bot that wants them, or several actions at once, uses [actionRun], which this is built on.
 *
 * ```
 * bot {
 *     act(PageSourceSpec.parse("cat:Pages to delete")) { page ->
 *         PageAction("delete ${wiki.namespaces.format(page.title)}") { wiki.pages.delete(page, "Cleanup") }
 *     }
 * }
 * ```
 *
 * @param pages the pages to work through.
 * @param plan the action for one page, or `null` to leave it.
 * @return the status to exit with, as [exitStatus] gives it.
 */
public suspend fun BotStart.act(pages: PageSource, plan: suspend ActionScope.(PageRef) -> PageAction?): Int =
    act(pages.pages(wiki), plan)

/** [act] over pages given as a flow, such as titles a script works out itself. */
public suspend fun BotStart.act(
    pages: Flow<PageRef>,
    plan: suspend ActionScope.(PageRef) -> PageAction?,
): Int = act(pages, if (options.ask) TerminalPrompt() else null, ::println, plan)

/** [act], asking [prompt] about each action when it is given, and writing each line to [output]. */
internal suspend fun BotStart.act(
    pages: Flow<PageRef>,
    prompt: Prompt?,
    output: (String) -> Unit,
    plan: suspend ActionScope.(PageRef) -> PageAction?,
): Int {
    val actions =
        Actions(this, if (options.save) options.stopPolicy(wiki) else StopPolicy.NONE, prompt, output)
    val report = actions.run(options.limit?.let { pages.take(it) } ?: pages, plan)
    output(report.toString())
    return report.exitStatus()
}

/** One run of [act], made by [actionRun]: its lines printed as they come, its report a [BotReport]. */
internal class Actions(
    private val start: BotStart,
    private val policy: StopPolicy,
    private val prompt: Prompt?,
    private val output: (String) -> Unit,
) {
    private val scope = ActionScope()

    suspend fun run(pages: Flow<PageRef>, plan: suspend ActionScope.(PageRef) -> PageAction?): BotReport {
        val report =
            actionRun(policy) {
                dryRun = !start.options.save
                source(pages)
                review = prompt?.let { AskEachAction(it)::review }
                onOutcome = ::print
                act { page ->
                    val action =
                        try {
                            scope.plan(page)
                        } catch (e: ActionSkipped) {
                            skip(e.reason)
                        }
                    action?.let {
                        PlannedAction(it.description) {
                            try {
                                it.perform()
                            } catch (e: ActionSkipped) {
                                skip(e.reason)
                            }
                        }
                    }
                }
            }
        return BotReport(
            processed = report.processed,
            saved = report.done,
            pending = report.pending,
            skipped = report.skipped,
            failed = report.failed,
            problems = report.problems.map { PageOutcome.Failed(it.ref, it.error) },
            stopped = report.stopped,
            notAttempted = report.notAttempted,
            stopReason = report.stopReason,
        )
    }

    private fun print(outcome: ActionOutcome) {
        val title = start.wiki.namespaces.format(outcome.ref.title)
        when (outcome) {
            is ActionOutcome.Pending -> line("would ${outcome.description}")
            is ActionOutcome.Done -> line(outcome.description)
            is ActionOutcome.Skipped -> line("$title: skipped, ${outcome.reason}")
            is ActionOutcome.Failed -> line("$title: failed, ${outcome.error.message}")
            is ActionOutcome.NotAttempted -> Unit
        }
    }

    private fun line(text: String) = output(displayable(text))
}

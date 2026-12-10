package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.Choice
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.TerminalPrompt
import com.fenakhay.kwikibot.bot.run.BotReport
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.StopReason
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.net.displayable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.takeWhile

/**
 * A change to a page that is not an edit, such as a move, a deletion, a protection or an upload, for [act] to
 * make once `--save` allows it.
 *
 * @property description what it does, as a person reads it before letting it happen: `delete Sandbox`.
 * @property perform makes the change. A [WikiError] it throws fails the page, and one that says the account
 *   or the wiki can go no further stops the run.
 */
public class PageAction(public val description: String, public val perform: suspend () -> Unit)

/** What [act] gives each page's plan, to leave the page alone with a reason. */
public class ActionScope internal constructor() {

    /** Leaves the page alone, saying why. */
    public fun skip(reason: String): Nothing = throw ActionSkipped(reason)
}

/** Thrown by [ActionScope.skip]. */
private class ActionSkipped(val reason: String) : Exception(reason)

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

/** One run of [act]: the counts, and why it stopped. */
internal class Actions(
    private val start: BotStart,
    private val policy: StopPolicy,
    private val prompt: Prompt?,
    private val output: (String) -> Unit,
) {
    private val scope = ActionScope()
    private val problems = mutableListOf<PageOutcome>()
    private var processed = 0
    private var done = 0
    private var pending = 0
    private var skipped = 0
    private var failed = 0
    private var notAttempted = 0
    private var stopReason: StopReason? = null
    private var askAll = false

    suspend fun run(pages: Flow<PageRef>, plan: suspend ActionScope.(PageRef) -> PageAction?): BotReport {
        if (start.options.save)
            stopCheck()?.let {
                return report(it)
            }
        pages
            .takeWhile { stopReason == null }
            .collect { page ->
                processed++
                try {
                    val action = scope.plan(page)
                    if (action == null) skip(page, "nothing to do") else make(page, action)
                } catch (e: ActionSkipped) {
                    skip(page, e.reason)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: WikiError) {
                    fail(page, e)
                    stopOn(e)
                } catch (e: IllegalArgumentException) {
                    fail(page, e)
                } catch (e: IllegalStateException) {
                    fail(page, e)
                }
            }
        return report(stopReason)
    }

    /** Makes [action] on [page], or says what it would make in a dry run. */
    private suspend fun make(page: PageRef, action: PageAction) {
        if (!start.options.save) {
            pending++
            line("would ${action.description}")
            return
        }
        when (review(action)) {
            REVIEW_SKIP -> return skip(page, "declined on review")
            REVIEW_QUIT -> return stop(StopReason.POLICY)
        }
        stopCheck()?.let {
            return stop(it)
        }
        action.perform()
        done++
        line(action.description)
    }

    /** What the person asked makes of [action]: [REVIEW_SAVE] when nobody is asked. */
    private suspend fun review(action: PageAction): String {
        val prompt = prompt ?: return REVIEW_SAVE
        if (askAll) return REVIEW_SAVE
        val answer = prompt.choose("${action.description}?", CHOICES)
        if (answer == REVIEW_ALL) askAll = true
        return answer
    }

    private fun skip(page: PageRef, reason: String) {
        skipped++
        line("${start.wiki.namespaces.format(page.title)}: skipped, $reason")
    }

    private fun fail(page: PageRef, error: Throwable) {
        failed++
        if (problems.size < BotReport.PROBLEM_LIMIT) problems += PageOutcome.Failed(page, error)
        line("${start.wiki.namespaces.format(page.title)}: failed, ${error.message}")
    }

    private fun stop(reason: StopReason) {
        notAttempted++
        processed--
        stopReason = reason
    }

    /** Stops the run when [error] says every action after it would fail the same way. */
    private fun stopOn(error: WikiError) {
        stopReason =
            when (error) {
                is WikiError.Auth -> StopReason.AUTH
                is WikiError.ReadOnly -> StopReason.READ_ONLY
                is WikiError.Configuration -> StopReason.CONFIGURATION
                is WikiError.Transport.Refused -> StopReason.REFUSED
                else -> null
            }
    }

    /** Why the stop policy says to stop, or `null` to go on; a policy that cannot be asked stops. */
    private suspend fun stopCheck(): StopReason? = runCatching {
        policy.mayContinue()
    }
        .fold(
            onSuccess = { if (it) null else StopReason.POLICY },
            onFailure = {
                if (it is CancellationException) currentCoroutineContext().ensureActive()
                StopReason.POLICY_UNREACHABLE
            },
        )

    private fun line(text: String) = output(displayable(text))

    private fun report(reason: StopReason?): BotReport =
        BotReport(
            processed = processed,
            saved = done,
            pending = pending,
            skipped = skipped,
            failed = failed,
            problems = problems.toList(),
            stopped = reason != null,
            notAttempted = notAttempted,
            stopReason = reason,
        )

    private companion object {
        const val REVIEW_SAVE = "save"
        const val REVIEW_SKIP = "skip"
        const val REVIEW_ALL = "all"
        const val REVIEW_QUIT = "quit"

        val CHOICES: List<Choice<String>> =
            listOf(
                Choice('q', "quit", REVIEW_QUIT),
                Choice('y', "do it", REVIEW_SAVE),
                Choice('n', "skip", REVIEW_SKIP),
                Choice('a', "do this and the rest", REVIEW_ALL),
            )
    }
}

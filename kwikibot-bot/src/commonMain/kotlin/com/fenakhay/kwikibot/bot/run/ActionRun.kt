package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock

/**
 * Works through pages doing something to each that is not an edit: deleting, moving, purging, protecting,
 * posting through a call of a bot's own. What [botRun] is to edits, with the same safety: the stop policy is
 * asked before anything is read and again before each action, right before each request that writes;
 * [ActionRunBuilder.limit] and [ActionRunBuilder.maxActions] cap the run; an error that says the account was
 * refused or the wiki is read-only stops it, as [stopReason] says, and any other fails the page alone; and a
 * dry run lists each action and does none.
 *
 * No page text is read, so `{{nobots}}` is not consulted: an action that should honour it reads the page
 * itself.
 *
 * ```
 * wiki.actionRun(wiki.stopPage()) {
 *     source(PageSourceSpec.parse("cat:Empty categories"), wiki)
 *     act { page -> PlannedAction("delete $page") { wiki.pages.delete(page, "Empty category") } }
 *     dryRun = false
 * }
 * ```
 *
 * @param stopPolicy what is asked before each action. A policy the block sets replaces it.
 * @param block what to run over, and how.
 */
public suspend fun actionRun(stopPolicy: StopPolicy, block: ActionRunBuilder.() -> Unit): ActionReport =
    run(null, stopPolicy, block)

/** [actionRun] over the pages of this wiki, its state bound to it before anything is read. */
public suspend fun Wiki.actionRun(stopPolicy: StopPolicy, block: ActionRunBuilder.() -> Unit): ActionReport =
    run(id, stopPolicy, block)

private suspend fun run(
    wiki: WikiId?,
    stopPolicy: StopPolicy,
    block: ActionRunBuilder.() -> Unit,
): ActionReport {
    val config =
        ActionRunBuilder().apply {
            this.stopPolicy = stopPolicy
            block()
        }
    val state = config.state
    require(config.concurrency >= 1) { "concurrency must be at least 1: ${config.concurrency}" }
    require(state != null || !config.retryFailures) { "retryFailures needs a state, whose failures to retry" }
    require(state != null || config.stateVersion == null) { "stateVersion needs a state to give it to" }
    val plan = requireNotNull(config.plan) { "an action run needs an action" }
    val source =
        if (state != null && config.retryFailures) state.failedPages().asFlow()
        else requireNotNull(config.source) { "an action run needs a source of pages" }
    state?.prepare(wiki, config.stateVersion)

    if (!config.dryRun) {
        stopCheck(config.stopPolicy)?.let { reason ->
            return config.finished(ActionReport(stopped = true, stopReason = reason))
        }
    }
    config.progress?.let { progress ->
        if (progress.maxEdits == null) progress.maxEdits = config.maxActions
        val expected = config.expectedPages ?: progress.total
        progress.total = listOfNotNull(expected, config.limit).minOrNull()
    }
    return config.finished(ActionRunner(config, plan).run(source))
}

private fun ActionRunBuilder.finished(report: ActionReport): ActionReport {
    progress?.finish()
    onFinished?.invoke(report)
    return report
}

private class ActionRunner(
    private val config: ActionRunBuilder,
    private val plan: suspend (PageRef) -> PlannedAction?,
) {
    private val gate = RunGate(config.stopPolicy, config.maxActions, config.concurrency)
    private val lock = Mutex()
    private val reviewing = Mutex()

    private var processed = 0
    private var done = 0
    private var pending = 0
    private var skipped = 0
    private var failed = 0
    private var notAttempted = 0
    private var resumed = 0
    private val problems = mutableListOf<ActionOutcome.Failed>()

    /**
     * Works through [source]. One page at a time, it takes no page once the run has stopped; with more, it
     * takes no more than it is working on.
     */
    suspend fun run(source: Flow<PageRef>): ActionReport {
        val state = config.state
        val admitted =
            if (state == null) {
                source
            } else {
                source.filter { ref ->
                    state.admit(ref, config.resume).also { admitted ->
                        if (!admitted) lock.withLock { resumed++ }
                    }
                }
            }
        val limit = config.limit
        val pages = (if (limit == null) admitted else admitted.take(limit)).takeWhile { !gate.stopped }

        if (config.concurrency == 1) {
            pages.collect { record(page(it)) }
        } else {
            val slots = Semaphore(config.concurrency)
            coroutineScope {
                pages.collect { ref ->
                    slots.acquire()
                    launch {
                        try {
                            record(page(ref))
                        } finally {
                            slots.release()
                        }
                    }
                }
            }
        }

        return ActionReport(
            processed = processed,
            done = done,
            pending = pending,
            skipped = skipped,
            failed = failed,
            problems = problems.toList(),
            stopped = gate.stopped,
            notAttempted = notAttempted,
            stopReason = gate.reason,
            resumed = resumed,
        )
    }

    /** One page: planned, listed in a dry run, reviewed, and done once the cap and the stop policy let it. */
    private suspend fun page(ref: PageRef): ActionOutcome {
        if (gate.stopped) return notAttempted(ref)
        return try {
            val action = plan(ref) ?: return ActionOutcome.Skipped(ref, "nothing to do")
            when {
                config.dryRun -> ActionOutcome.Pending(ref, action.description)
                else ->
                    when (reviewed(ref, action)) {
                        ActionDecision.SKIP -> ActionOutcome.Skipped(ref, "declined on review")
                        ActionDecision.STOP -> notAttempted(ref)
                        ActionDecision.PERFORM ->
                            if (!gate.claim()) {
                                notAttempted(ref)
                            } else {
                                gate.writing({ notAttempted(ref) }) {
                                    action.perform()
                                    ActionOutcome.Done(ref, action.description)
                                }
                            }
                    }
            }
        } catch (skip: SkipPage) {
            ActionOutcome.Skipped(ref, skip.reason)
        } catch (e: CancellationException) {
            throw e
        } catch (e: WikiError) {
            gate.stopOn(e)
            ActionOutcome.Failed(ref, e)
        } catch (e: IllegalArgumentException) {
            ActionOutcome.Failed(ref, e)
        } catch (e: IllegalStateException) {
            ActionOutcome.Failed(ref, e)
        }
    }

    /**
     * What [ActionRunBuilder.review] makes of [action], one at a time; [ActionDecision.STOP] stops the run.
     */
    private suspend fun reviewed(ref: PageRef, action: PlannedAction): ActionDecision {
        val review = config.review ?: return ActionDecision.PERFORM
        return reviewing.withLock {
            if (gate.stopped) return@withLock ActionDecision.STOP
            review(ref, action).also { if (it == ActionDecision.STOP) gate.stopFor(StopReason.POLICY) }
        }
    }

    private fun notAttempted(ref: PageRef): ActionOutcome =
        ActionOutcome.NotAttempted(ref, gate.whyNotAttempted)

    /** Counts [outcome], keeps it if it failed, and hands it on, one outcome at a time. */
    private suspend fun record(outcome: ActionOutcome) {
        lock.withLock {
            if (outcome !is ActionOutcome.NotAttempted) processed++
            when (outcome) {
                is ActionOutcome.Done -> done++
                is ActionOutcome.Pending -> pending++
                is ActionOutcome.Skipped -> skipped++
                is ActionOutcome.Failed -> {
                    failed++
                    if (problems.size < BotReport.PROBLEM_LIMIT) problems += outcome
                }
                is ActionOutcome.NotAttempted -> notAttempted++
            }
            config.state?.record(outcome)
            config.progress?.record(outcome)
            config.onOutcome?.invoke(outcome)
        }
    }
}

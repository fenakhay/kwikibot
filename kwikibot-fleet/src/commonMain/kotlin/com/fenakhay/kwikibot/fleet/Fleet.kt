package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.run.ActionOutcome
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.bot.run.StopReason
import com.fenakhay.kwikibot.client.Family
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.BeforeWrite
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

/**
 * Runs many bots in one process.
 *
 * One lane per bot: bots run at the same time as each other, and one at a time within a bot, since a bot's
 * runs would contend for its own state and gain nothing. What goes wrong in a run stays in that run, and its
 * lane takes the next. Bots on one account share one session through [Accounts], and all of them answer to
 * one [SharedStop].
 *
 * A host: it knows nothing of terminals, databases or web pages. [runs] and [events] are what one is built
 * on. Nothing is kept once the process ends.
 *
 * Its methods may be called from any thread, and [scope] may be on any dispatcher.
 *
 * @param bots the bots.
 * @param accounts where their wikis come from.
 * @param endpoint which wiki they edit.
 * @param stop what every run answers to.
 * @param scope where the lanes run; closing the fleet means cancelling it, which ends every run still to end
 *   as [RunStatus.CANCELLED].
 * @param directory where runs may write files, or `null` where there is no filesystem.
 * @param questions who answers a run's question. No one, by default, so the answer is no.
 * @param clock what the time is, for schedules.
 * @param out where each line goes. Lines start with the bot's id, since lanes share the output.
 * @param heartbeat how often a run that hands pages to [RunContext.outcomes] says how far it has got.
 */
@OptIn(ExperimentalAtomicApi::class)
public class Fleet(
    bots: List<Bot>,
    private val accounts: Accounts,
    private val endpoint: ApiEndpoint,
    private val stop: StopPolicy,
    private val scope: CoroutineScope,
    private val directory: Path? = null,
    private val questions: suspend (String, Question) -> Boolean = { _, _ -> false },
    private val clock: Clock = Clock.System,
    private val out: (String) -> Unit = {},
    private val heartbeat: Duration = 30.seconds,
) {

    /** The bots this fleet runs. */
    public val registry: BotRegistry = BotRegistry(bots)

    private val state = MutableStateFlow<List<RunView>>(emptyList())
    private val happening = MutableSharedFlow<FleetEvent>(extraBufferCapacity = EVENT_BUFFER)
    private val jobs = MutableStateFlow<Map<Long, Job>>(emptyMap())
    private val nextId = AtomicLong(1L)

    private val lanes = bots.associate { it.id to Channel<Job>(Channel.UNLIMITED) }

    init {
        bots.forEach { bot -> scope.launch { work(lanes.getValue(bot.id)) } }
    }

    /**
     * Every run this fleet has been asked for, oldest first, each as it last stood. A run's view is never
     * dropped, and once it ends it holds its counts, why it stopped and how it failed, so a host that keeps
     * runs of its own stores each by its id from here. A collector may miss a change made between two it
     * sees, never the last.
     */
    public val runs: StateFlow<List<RunView>> = state

    /**
     * What is happening, as it happens, for showing. A collector sees only what follows its collecting, and
     * one that falls behind may miss events; [runs] is the record that misses nothing.
     */
    public val events: SharedFlow<FleetEvent> = happening

    /**
     * Queues a run of the bot called [id] in its lane.
     *
     * @param id which bot.
     * @param options the common flags to give it.
     * @param arguments the rest of its command line.
     * @return what to call the run.
     */
    public fun start(
        id: String,
        options: CommonOptions = CommonOptions(),
        arguments: List<String> = emptyList(),
    ): Long {
        val bot = registry.get(id)
        return queue(bot, QueuedRun(claimNext(bot.id), options, arguments))
    }

    /**
     * Queues a run of the bot called [id] under [runId], an id its host chose, such as the one it keeps the
     * run under in a database of its own. The ids the fleet makes up for other runs pass it by.
     *
     * @throws IllegalArgumentException if a run of this fleet already has [runId]; nothing is started.
     */
    public fun start(id: String, options: CommonOptions, arguments: List<String>, runId: Long): Long {
        val bot = registry.get(id)
        require(claim(runId, bot.id)) { "run $runId already exists" }
        nextId.change { maxOf(it, runId + 1) }
        return queue(bot, QueuedRun(runId, options, arguments))
    }

    /**
     * Takes the next id for a queued run of [botId], passing by one a host has taken for a run of its own.
     */
    @NotCoverable("only a host taking the same id from another thread at that instant makes it draw again")
    private fun claimNext(botId: String): Long {
        var runId = nextId.fetchAndAdd(1L)
        while (!claim(runId, botId)) runId = nextId.fetchAndAdd(1L)
        return runId
    }

    /** Takes [runId] for a queued run of [botId], unless a run already has it. */
    private fun claim(runId: Long, botId: String): Boolean {
        var free = false
        state.update { current ->
            free = current.none { it.id == runId }
            if (free) current + RunView(runId, botId, RunStatus.QUEUED) else current
        }
        return free
    }

    /** Puts [run], whose id is claimed, in [bot]'s lane. */
    private fun queue(bot: Bot, run: QueuedRun): Long {
        val job = scope.launch(start = CoroutineStart.LAZY) { execute(bot, run) }
        jobs.update { it + (run.id to job) }
        job.invokeOnCompletion { cause -> ended(run.id, bot.id, cause) }
        val _ = lanes.getValue(bot.id).trySend(job)
        return run.id
    }

    /**
     * Stops a run: one in its lane stops at once, and one being worked on at its next chance.
     *
     * @return whether there was such a run still to stop.
     */
    public fun cancel(runId: Long): Boolean {
        val run = state.value.firstOrNull { it.id == runId } ?: return false
        if (run.status.isFinished) return false
        cancelJob(runId)
        return true
    }

    /** Cancels the job of [runId], which a run claimed on another thread a moment ago does not have yet. */
    @NotCoverable("only a cancel landing between a run being claimed and being queued finds no job")
    private fun cancelJob(runId: Long) {
        jobs.value[runId]?.cancel()
    }

    /** Waits until every run asked for so far has ended. */
    public suspend fun awaitIdle() {
        val _ = state.first { views -> views.all { it.status.isFinished } }
    }

    /**
     * Runs each bot that has a schedule when it comes round, until the calling coroutine is cancelled.
     *
     * @throws IllegalArgumentException for [CommonOptions.ask], since nobody waits at a terminal for runs on
     *   a schedule.
     */
    public suspend fun serve(options: CommonOptions = CommonOptions()): Unit = coroutineScope {
        require(!options.ask) { "--ask needs somebody at the terminal, and runs on a schedule have nobody" }
        registry.all.forEach { bot ->
            val schedule = bot.schedule ?: return@forEach
            launch {
                var after = clock.now()
                while (true) {
                    val firing = schedule.next(after)
                    delay(firing - clock.now())
                    after = firing
                    val waiting = state.value.any { it.botId == bot.id && it.status == RunStatus.QUEUED }
                    if (!waiting) {
                        val _ = start(bot.id, options)
                    }
                }
            }
        }
        awaitCancellation()
    }

    /** Starts each run in turn. One cancelled before now ended when it was cancelled, and takes no time. */
    private suspend fun work(lane: Channel<Job>) {
        while (true) lane.receive().join()
    }

    /**
     * Settles a run however its job came to end. Most have said how by now. One cancelled before its body
     * began has not, nor has one that met something other than an `Exception`.
     */
    private fun ended(runId: Long, botId: String, cause: Throwable?) {
        jobs.update { it - runId }
        if (cause == null || cause is CancellationException) {
            finish(runId, botId, RunStatus.CANCELLED)
        } else {
            update(runId) { it.copy(failure = cause.toString()) }
            finish(runId, botId, RunStatus.FAILED)
        }
    }

    private suspend fun execute(bot: Bot, run: QueuedRun) {
        finish(run.id, bot.id, RunStatus.RUNNING)
        try {
            val wiki = accounts.wiki(endpoint, bot.account)
            whyNotSave(wiki, run.options)?.let { error(it) }
            // The other wikis the run opened where its account may not save, and why: it only reads those.
            val readOnly = MutableStateFlow(emptyMap<ApiEndpoint, String>())
            withContext(BeforeWrite { _, to -> readOnly.value[to] }) {
                bot.run(HostedContext(bot, run, wiki, readOnly))
            }
            finish(run.id, bot.id, RunStatus.DONE)
        } catch (e: CancellationException) {
            finish(run.id, bot.id, RunStatus.CANCELLED)
            throw e
        } catch (e: Declined) {
            update(run.id) { it.copy(stoppedBecause = e.message) }
            finish(run.id, bot.id, RunStatus.DECLINED)
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            update(run.id) { it.copy(failure = e.message ?: e.toString()) }
            line(bot.id, emptyList(), "failed: ${e.message ?: e}")
            finish(run.id, bot.id, RunStatus.FAILED)
        }
    }

    /**
     * Why a run with [options] may not save on [wiki] as the account it is open as, or `null` if it may, as
     * `botMain` asks of the account it logs in with, since each bot here may have its own.
     */
    private fun whyNotSave(wiki: Wiki, options: CommonOptions): String? {
        val identity = wiki.identity
        val server = wiki.transport.endpoint.server
        return when {
            !options.save -> null
            identity.isAnonymous -> "not logged in on $server: the wiki sees an anonymous user"
            !identity.isBot && !options.trial ->
                "${identity.name} is not in the bot group on $server; not saving without --trial"
            else -> null
        }
    }

    /** Moves a run on to [status], unless it has already ended, since an ending is final. */
    private fun finish(runId: Long, botId: String, status: RunStatus) {
        var changed = false
        state.update { views ->
            changed = false
            views.map { view ->
                if (view.id != runId || view.status.isFinished) {
                    view
                } else {
                    changed = true
                    view.copy(status = status)
                }
            }
        }
        if (changed) announce(runId, botId, status)
    }

    private fun announce(runId: Long, botId: String, status: RunStatus) {
        val _ = happening.tryEmit(FleetEvent.Changed(runId, botId, status))
    }

    private fun update(runId: Long, change: (RunView) -> RunView) {
        state.update { views -> views.map { if (it.id == runId) change(it) else it } }
    }

    private fun line(botId: String, steps: List<String>, message: String) {
        out("[$botId${steps.joinToString("") { " > $it" }}] $message")
    }

    private class QueuedRun(val id: Long, val options: CommonOptions, val arguments: List<String>)

    private inner class HostedContext(
        private val bot: Bot,
        private val run: QueuedRun,
        override val wiki: Wiki,
        private val readOnly: MutableStateFlow<Map<ApiEndpoint, String>>,
        private val steps: List<String> = emptyList(),
    ) : RunContext {
        private val started = TimeSource.Monotonic.markNow()
        private var lastBeat = started.elapsedNow()

        override val stopPolicy: StopPolicy = StopPolicy {
            val allowed = runCatching {
                stop.mayContinue()
            }
                .getOrElse { failure ->
                    if (failure !is CancellationException) stopped("the stop policy could not be read")
                    throw failure
                }
            if (!allowed) stopped("the stop policy says to stop")
            allowed
        }

        override val options: CommonOptions
            get() = run.options

        override val arguments: List<String>
            get() = run.arguments

        override val directory: Path?
            get() = this@Fleet.directory?.let { Path(it, bot.id, run.id.toString()) }

        // A saving run reads a wiki where its account may not save, as when it is in the bot group on its own
        // wiki and not on Commons, and writes nothing there.
        override suspend fun open(language: LangCode, family: Family): Wiki =
            accounts.wiki(family.endpoint(language), bot.account).also { opened ->
                val why = whyNotSave(opened, run.options) ?: return@also
                readOnly.update { it + (opened.transport.endpoint to why) }
            }

        override fun say(message: String, level: RunContext.Level) {
            line(bot.id, steps, message)
            val _ = happening.tryEmit(FleetEvent.Said(run.id, bot.id, steps, message, level))
        }

        override fun expect(items: Int) {
            update(run.id) { it.copy(expected = it.expected + items) }
        }

        override fun stopped(reason: String) {
            update(run.id) { it.copy(stoppedBecause = it.stoppedBecause ?: reason) }
        }

        override suspend fun <T> step(name: String, work: suspend (RunContext) -> T): T =
            work(HostedContext(bot, run, wiki, readOnly, steps + name))

        override suspend fun ask(question: Question): Boolean {
            finish(run.id, bot.id, RunStatus.WAITING)
            val answer = questions(bot.id, question.copy(runId = run.id))
            finish(run.id, bot.id, RunStatus.RUNNING)
            return answer
        }

        override suspend fun mayContinue(): Boolean = runCatching {
            stopPolicy.mayContinue()
        }
            .getOrElse { failure ->
                if (failure is CancellationException) throw failure
                false
            }

        override val outcomes: (PageOutcome) -> Unit = { outcome ->
            counted(
                (outcome as? PageOutcome.NotAttempted)?.reason,
                saved = outcome is PageOutcome.Saved,
            )
        }

        override val actionOutcomes: (ActionOutcome) -> Unit = { outcome ->
            counted(
                (outcome as? ActionOutcome.NotAttempted)?.reason,
                saved = outcome is ActionOutcome.Done,
            )
        }

        /** Counts one page, [saved] or not, or one not attempted for [notAttempted], and beats the heart. */
        private fun counted(notAttempted: StopReason?, saved: Boolean) {
            if (notAttempted != null) stopped("the run stopped early: ${notAttempted.name.lowercase()}")
            update(run.id) {
                it.copy(
                    seen = it.seen + if (notAttempted != null) 0 else 1,
                    saved = it.saved + if (saved) 1 else 0,
                )
            }
            val now = started.elapsedNow()
            if (now - lastBeat >= heartbeat) {
                lastBeat = now
                val view = state.value.first { it.id == run.id }
                val of = if (view.expected > 0) " of ${view.expected}" else ""
                say("${view.seen}$of pages, ${view.saved} saved")
            }
        }
    }

    private companion object {
        const val EVENT_BUFFER = 256
    }
}

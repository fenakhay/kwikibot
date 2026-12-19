package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.BotPolicy
import com.fenakhay.kwikibot.bot.EditPermission
import com.fenakhay.kwikibot.bot.source.chunked
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.EditBuilder
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.net.transport.BeforeWrite
import com.fenakhay.kwikibot.net.transport.WriteWithheld
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal val log = KotlinLogging.logger("com.fenakhay.kwikibot.bot.run.BotRun")

/**
 * How many pages a run with a progress but no total lists ahead of its work, so the total comes out early.
 */
private const val LIST_AHEAD = 5_000

/** Thrown by [BotRunBuilder.skip] to abandon one page with a reason. */
internal open class SkipPage(val reason: String) : Exception(reason)

/**
 * Works through pages: read, transform, save.
 *
 * The shape every bot has, so it is written once. Reads run concurrently up to
 * [BotRunBuilder.readConcurrency]; writes are bounded separately and paced by the wiki's throttle, so a run
 * overlaps its reads without ever hammering the wiki with edits. Every request still waits for room within
 * the client's limit on requests in flight, three unless the client was told otherwise.
 *
 * A run that saves reads every page fresh, never from a response cache: an edit is computed from the text it
 * replaces, and that has to be the text the wiki has now.
 *
 * The run stops at the first refusal it cannot attribute to the page, such as a session that cannot be
 * restored or a wiki in read-only mode, rather than grinding through thousands of pages failing the same way.
 * Once stopped, it takes no more pages from the source.
 *
 * A run that saves checks its stop policy before reading anything. If the policy says stop, or cannot be
 * checked, the run reads and saves nothing and its report has [BotReport.stopped] set, with
 * [StopReason.POLICY] or [StopReason.POLICY_UNREACHABLE].
 */
public suspend fun botRun(
    pages: PageService,
    stopPolicy: StopPolicy,
    exclusionPolicy: BotPolicy?,
    block: BotRunBuilder.() -> Unit,
): BotReport = run(pages, null, stopPolicy, exclusionPolicy, block)

/** [botRun] on [wiki], when the run knows it, so its state is bound to it before anything is read. */
private suspend fun run(
    pages: PageService,
    wiki: WikiId?,
    stopPolicy: StopPolicy,
    exclusionPolicy: BotPolicy?,
    block: BotRunBuilder.() -> Unit,
): BotReport =
    run(pages, wiki) {
        this.stopPolicy = stopPolicy
        this.exclusionPolicy = exclusionPolicy
        block()
    }

/**
 * Works through pages: read, transform, save.
 *
 * Choosing no stop policy here is why this is deprecated: a run that saves without one cannot be stopped from
 * the wiki, and logs a warning saying so. It works as it did, and ignores `{{nobots}}` unless told otherwise.
 */
@Deprecated(
    "Name the stop policy and the exclusion policy, StopPolicy.NONE and null if you mean none. " +
        "Deprecated since kwikibot 1.5.0, to be removed in 2.0.0.",
    ReplaceWith("botRun(pages, StopPolicy.NONE, null, block)", "com.fenakhay.kwikibot.bot.run.StopPolicy"),
)
public suspend fun botRun(pages: PageService, block: BotRunBuilder.() -> Unit): BotReport =
    run(pages, null, block)

/**
 * The run [block] describes, over [pages] of [wiki].
 *
 * A run that saves checks its stop policy before anything is read, failing closed, so a stopped bot does not
 * even start.
 */
private suspend fun run(pages: PageService, wiki: WikiId?, block: BotRunBuilder.() -> Unit): BotReport {
    val config = BotRunBuilder().apply(block)
    val state = config.state
    require(state != null || !config.retryFailures) { "retryFailures needs a state, whose failures to retry" }
    require(state != null || config.stateVersion == null) { "stateVersion needs a state to give it to" }
    val source =
        if (config.retryFailures) null else requireNotNull(config.source) { "a run needs a source of pages" }
    val transform = requireNotNull(config.transform) { "a run needs a transform" }
    state?.prepare(wiki, config.versionFor(state))

    if (!config.dryRun) {
        if (!config.stopPolicyChosen) {
            log.warn {
                "This run saves with no stop policy, so the wiki cannot stop it. See Wiki.stopPage."
            }
        }
        stopCheck(config.stopPolicy)?.let { reason ->
            return config.finished(BotReport(stopped = true, stopReason = reason))
        }
    }

    val sourceText = config.sourceText?.takeIf { config.readsSourceText && source != null }
    val pagesToRun =
        when {
            source == null -> checkNotNull(state).failedPages().asFlow().map { Work(it) }
            sourceText != null -> sourceText.map { Work(it.ref, it) }
            else -> source.map { Work(it) }
        }
    config.progress?.let { progress ->
        if (progress.maxEdits == null) progress.maxEdits = config.maxEdits
        val expected = config.expectedPages ?: progress.total
        progress.total = listOfNotNull(expected, config.limit).minOrNull()
    }
    val runner = Runner(pages, config, transform)
    return config.finished(runner.run(pagesToRun))
}

/** A page for a run to work on, with its text when the source gave it and the run may use it. */
private data class Work(val ref: PageRef, val content: PageContent? = null)

/** Hands [report] to whatever is told of the end of the run, and returns it. */
private fun BotRunBuilder.finished(report: BotReport): BotReport {
    progress?.finish(report)
    flagReport?.finish(report)
    onFinished?.invoke(report)
    return report
}

/**
 * Runs a bot over the pages of a wiki, as this account.
 *
 * Honours `{{nobots}}` and `{{bots}}` for this account, which [block] can change by setting
 * [BotRunBuilder.exclusionPolicy], `null` to opt out.
 *
 * @param stopPolicy what is checked before every save. [stopPage] is the usual one; [StopPolicy.NONE] says
 *   the bot needs none, as for a dry run. A policy [block] sets replaces it.
 * @param block what to run over, and how.
 */
public suspend fun Wiki.botRun(stopPolicy: StopPolicy, block: BotRunBuilder.() -> Unit): BotReport =
    run(pages, id, stopPolicy, BotPolicy(identity.name)) {
        categoryPrefixes = namespaces[Namespace.CATEGORY]?.prefixes.orEmpty().toSet()
        block()
    }

/**
 * Runs a bot over the pages of a wiki.
 *
 * Choosing no stop policy here is why this is deprecated: a run that saves without one cannot be stopped from
 * the wiki, and logs a warning saying so. It works as it did, and ignores `{{nobots}}` unless told otherwise.
 */
@Deprecated(
    "Name the stop policy, with stopPage() or StopPolicy.NONE. The new form also honours {{nobots}} " +
        "as this account unless told not to. Deprecated since kwikibot 1.5.0, to be removed in 2.0.0.",
    ReplaceWith(
        "botRun(StopPolicy.NONE) { exclusionPolicy = null; block() }",
        "com.fenakhay.kwikibot.bot.run.StopPolicy",
    ),
)
public suspend fun Wiki.botRun(block: BotRunBuilder.() -> Unit): BotReport = run(pages, id, block)

/**
 * A stop policy on a page of this wiki, by convention `User:<account>/Stop`.
 *
 * The page has to exist and say `false` for the bot to run, so an administrator stops it by editing the page,
 * and a bot whose page was never made does not start.
 */
public fun Wiki.stopPage(title: String = "User:${identity.name}/Stop"): StopPolicy =
    StopPolicy.page(pages, ref(title))

/**
 * Why [policy] says to stop, or `null` if it says to go on. A check that throws is a reason to stop.
 *
 * Cancelling the run ends it here. A policy's own `withTimeout` throws a cancellation too, with the run still
 * alive, and that is a check that could not answer.
 */
private suspend fun stopCheck(policy: StopPolicy): StopReason? = runCatching {
    policy.mayContinue()
}
    .fold(
        onSuccess = { if (it) null else StopReason.POLICY },
        onFailure = {
            if (it is CancellationException) currentCoroutineContext().ensureActive()
            StopReason.POLICY_UNREACHABLE
        },
    )

private class Runner(
    private val pages: PageService,
    private val config: BotRunBuilder,
    private val transform: suspend (PageContent) -> Edit?,
) {
    init {
        require(config.conflictRetries >= 0) {
            "conflictRetries must not be negative: ${config.conflictRetries}"
        }
    }

    private val batches = Semaphore(config.readConcurrency)
    private val writes = Semaphore(config.writeConcurrency)
    private val lock = Mutex()
    private val reviewing = Mutex()

    private var processed = 0
    private var saved = 0
    private var pending = 0
    private var skipped = 0
    private var refused = 0
    private var failed = 0
    private var notAttempted = 0
    private var resumed = 0
    private val problems = mutableListOf<PageOutcome>()

    @OptIn(ExperimentalAtomicApi::class) private val editsClaimed = AtomicInt(0)

    @OptIn(ExperimentalAtomicApi::class) private val capReached = AtomicBoolean(false)

    /** Takes one of the edits this run may make, or says none are left and stops the run. */
    @OptIn(ExperimentalAtomicApi::class)
    private fun claimEdit(): Boolean {
        val most = config.maxEdits ?: return true
        if (editsClaimed.fetchAndAdd(1) < most) return true
        capReached.store(true)
        return false
    }

    /** Why the run must not save again; the first reason found wins. Reaching the cap is not one. */
    @OptIn(ExperimentalAtomicApi::class) private val stopReason = AtomicReference<StopReason?>(null)

    @OptIn(ExperimentalAtomicApi::class)
    private val stopped: Boolean
        get() = stopReason.load() != null || capReached.load()

    /**
     * Works through [source] and reports on it. A stopped run asks the source for no more pages, so it does
     * not go on listing a category it will never edit. A run that shows [BotRunBuilder.progress] with no
     * total lists up to [LIST_AHEAD] pages ahead of its work, so that the total is known once the source
     * ends.
     */
    @OptIn(ExperimentalAtomicApi::class)
    suspend fun run(source: Flow<Work>): BotReport {
        val state = config.state
        val remaining =
            if (state == null) {
                source
            } else {
                source.filter { (ref) ->
                    state.admit(ref, config.resume).also { admitted ->
                        if (!admitted) {
                            resumed++
                            config.progress?.resumedOne()
                        }
                    }
                }
            }
        val limited = config.limit?.let { remaining.take(it) } ?: remaining
        val progress = config.progress
        val listed =
            if (progress == null || progress.total != null) {
                limited
            } else {
                limited
                    .onEach { progress.foundOne() }
                    .onCompletion { if (it == null) progress.sourceEnded() }
                    .buffer(LIST_AHEAD)
            }

        coroutineScope {
            listed
                .takeWhile { !stopped }
                .chunked(config.readBatch)
                .collect { batch ->
                    batches.acquire()
                    this@coroutineScope.launch {
                        try {
                            work(batch) { record(it) }
                        } finally {
                            batches.release()
                        }
                    }
                }
        }

        return BotReport(
            processed = processed,
            saved = saved,
            pending = pending,
            skipped = skipped,
            refused = refused,
            failed = failed,
            problems = problems.toList(),
            stopped = stopped,
            notAttempted = notAttempted,
            stopReason = stopReason.load() ?: StopReason.POLICY.takeIf { capReached.load() },
            resumed = resumed,
        )
    }

    /**
     * One batch: read it, then work on its pages side by side, reporting each as it is done.
     *
     * A batch of one is read as a single page, so a run that has not asked for batching asks the wiki for one
     * page at a time. The batch is one request, so a failure to fetch is a failure for all of it.
     */
    private suspend fun work(given: List<Work>, send: suspend (PageOutcome) -> Unit) {
        if (stopped) return given.forEach { send(notAttempted(it.ref)) }
        val work = if (config.dryRun) given else confirmed(given, send)
        if (work.isEmpty()) return
        val batch = work.map { it.ref }

        val contents =
            try {
                contentsOf(work)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WikiError) {
                stopOn(e)
                return batch.forEach { send(PageOutcome.Failed(it, e)) }
            }

        if (batch.size == 1) return send(recorded(batch.single(), contents[batch.single()]))

        coroutineScope { batch.forEach { ref -> launch { send(recorded(ref, contents[ref])) } } }
    }

    /**
     * The pages of a run that saves that are to be read from the wiki: those the source gave no text for, and
     * those whose text the transform would change. The rest are reported left alone, without a request.
     */
    private suspend fun confirmed(work: List<Work>, send: suspend (PageOutcome) -> Unit): List<Work> =
        work.mapNotNull { item ->
            val content = item.content ?: return@mapNotNull item
            when (val reason = withContext(Dispatchers.Default) { leaveAlone(content) }) {
                null -> Work(item.ref)
                else -> {
                    send(
                        PageOutcome.Skipped(item.ref, reason).also {
                            config.state?.record(it, content.revisionId)
                        }
                    )
                    null
                }
            }
        }

    /**
     * Why the source's text says to leave a page alone, or `null` when the transform would change it, or
     * cannot tell without the wiki's text: a transform that fails on the source's text is run again on the
     * wiki's, which reports what goes wrong.
     */
    private suspend fun leaveAlone(content: PageContent): String? =
        try {
            val edit = transform(content)
            when {
                edit == null -> "no change needed"
                edit.section == null && edit.text == content.text -> "no change needed"
                else -> null
            }
        } catch (skip: SkipPage) {
            skip.reason
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        } catch (_: WikiError) {
            null
        }

    /** The batch's pages: the text the source gave with a page, and the wiki's for the rest. */
    private suspend fun contentsOf(work: List<Work>): Map<PageRef, PageContent> {
        val given = work.mapNotNull { (ref, content) -> content?.let { ref to it } }.toMap()
        if (given.size == work.size) return given
        val unread = work.filter { it.content == null }.map { it.ref }
        return if (given.isEmpty()) read(unread) else read(unread) + given
    }

    /** One page, written to the run's [RunState] before it is reported, with the revision it was read at. */
    private suspend fun recorded(ref: PageRef, content: PageContent?): PageOutcome =
        page(ref, content).also { config.state?.record(it, content?.revisionId) }

    /**
     * The batch's pages as the wiki has them.
     *
     * A run that saves reads past any response cache, since an edit replaces the text it was computed from
     * and a cache can be hours behind. A dry run may use one, which is what a cache is for while a bot is
     * being written.
     */
    private suspend fun read(batch: List<PageRef>): Map<PageRef, PageContent> =
        when {
            !config.dryRun -> pages.freshContents(batch)
            batch.size == 1 -> {
                val ref = batch.single()
                pages.content(ref)?.let { mapOf(ref to it) }.orEmpty()
            }
            else -> pages.contents(batch)
        }

    /**
     * One page, from what was read of it. A refusal the transform or the wikitext raises fails the page, not
     * the run, so the page is recorded and a resumed run does not meet it again first.
     */
    private suspend fun page(ref: PageRef, content: PageContent?): PageOutcome {
        val create = config.create
        return try {
            when {
                stopped -> notAttempted(ref)
                content != null -> decide(ref, content)
                create != null -> create(ref, create)
                else -> PageOutcome.Missing(ref)
            }
        } catch (skip: SkipPage) {
            PageOutcome.Skipped(ref, skip.reason)
        } catch (e: CancellationException) {
            throw e
        } catch (e: WikiError) {
            stopOn(e)
            PageOutcome.Failed(ref, e)
        } catch (e: IllegalArgumentException) {
            PageOutcome.Failed(ref, e)
        } catch (e: IllegalStateException) {
            PageOutcome.Failed(ref, e)
        }
    }

    /** Why a policy refused a page, carried back out of the dispatched block. */
    private class Refusal(val reason: String)

    /** The accounts [BotRunBuilder.skipLastEditedBy] names, spelled as MediaWiki stores a name. */
    private val skippedEditors: Set<String> = config.skipLastEditedBy.map(::userName).toSet()

    /**
     * Why [content]'s last edit leaves the page alone, or `null` when it does not. A revision that does not
     * say when it was made, or by whom, does not leave the page alone for that.
     */
    private fun lastEditSkip(content: PageContent): String? {
        val editor = content.user?.let(::userName)
        if (editor != null && editor in skippedEditors) return "last edited by $editor"
        val within = config.skipEditedWithin ?: return null
        val age = config.clock.now() - (content.timestamp ?: return null)
        return if (age < within) "last edited ${age.inWholeSeconds.seconds} ago, within $within" else null
    }

    /** [name] as MediaWiki stores it: spaces for underscores, the first letter in upper case. */
    private fun userName(name: String): String =
        name.replace('_', ' ').trim().replaceFirstChar { it.uppercase() }

    /**
     * What to do with a page whose content has been read, with [retries] tries left after an edit conflict
     * and the edit already [claimed] from the cap by an earlier try.
     *
     * A resumed run leaves a page it already decided at this revision unchanged, since the transform would
     * decide the same again.
     *
     * The exclusion policy and the transform run on [Dispatchers.Default]. Parsing a page and working out an
     * edit is the one part of a run that is real work for the processor rather than waiting on a wiki, and
     * `suspend fun main` gives a bot a single thread. Left where it lands, every page's parse would queue
     * behind the last: the reads would overlap and the thinking would not. Dispatching is what makes
     * readConcurrency mean pages in parallel rather than only requests in flight.
     *
     * The exclusion policy is checked before the transform runs, not before the save: computing an edit for
     * an excluded page wastes the work and leaves a computed edit that could still be saved. So is the page's
     * last edit, for [BotRunBuilder.skipEditedWithin] and [BotRunBuilder.skipLastEditedBy].
     */
    private suspend fun decide(
        ref: PageRef,
        content: PageContent,
        retries: Int = config.conflictRetries,
        claimed: Boolean = false,
    ): PageOutcome {
        val settled =
            if (config.resume && config.state?.pin(ref) == content.revisionId) PageOutcome.Unchanged(ref)
            else lastEditSkip(content)?.let { PageOutcome.Skipped(ref, it) }
        if (settled != null) return settled

        val edit =
            withContext(Dispatchers.Default) {
                val exclusion = config.exclusionPolicy?.check(content.text)
                if (exclusion is EditPermission.Denied) {
                    return@withContext Refusal(exclusion.reason)
                }
                transform(content)
            }

        if (edit is Refusal) return PageOutcome.Skipped(ref, "excluded by ${edit.reason}")
        if (edit !is Edit) return PageOutcome.Skipped(ref, "no change needed")

        val tripped = if (edit.section == null) guarded(content.text, edit.text) else null
        return when {
            edit.section == null && edit.text == content.text -> PageOutcome.Unchanged(ref)
            tripped != null -> PageOutcome.Failed(ref, tripped)
            config.dryRun -> PageOutcome.Pending(ref, edit, content.text, content.revisionId)
            else -> saveReviewed(ref, content, edit, retries, claimed)
        }
    }

    /** [edit] saved, once [BotRunBuilder.review] lets it and the cap on edits has room for it. */
    private suspend fun saveReviewed(
        ref: PageRef,
        content: PageContent,
        edit: Edit,
        retries: Int,
        claimed: Boolean,
    ): PageOutcome =
        when (val decision = reviewed(content, edit)) {
            EditDecision.Skip -> PageOutcome.Skipped(ref, "declined on review")
            EditDecision.Stop -> notAttempted(ref)
            EditDecision.Save -> saveClaimed(ref, content, edit, retries, claimed)
            is EditDecision.Changed -> {
                val changed = decision.edit
                val tripped = if (changed.section == null) guarded(content.text, changed.text) else null
                when {
                    changed.section == null && changed.text == content.text -> PageOutcome.Unchanged(ref)
                    tripped != null -> PageOutcome.Failed(ref, tripped)
                    else -> saveClaimed(ref, content, changed, retries, claimed)
                }
            }
        }

    /** [edit] saved once the cap on edits has room for it, and tried again after an edit conflict. */
    private suspend fun saveClaimed(
        ref: PageRef,
        content: PageContent,
        edit: Edit,
        retries: Int,
        claimed: Boolean,
    ): PageOutcome =
        if (!claimed && !claimEdit()) notAttempted(ref) else retried(ref, save(ref, content, edit), retries)

    private val guards: EditGuards =
        config.guards.copy(categoryPrefixes = config.guards.categoryPrefixes + config.categoryPrefixes)

    /**
     * Why [BotRunBuilder.guards] stop an edit from [before] to [after], or `null` when they let it through.
     */
    private fun guarded(before: String, after: String): GuardTripped? =
        if (guards.active) guards.check(before, after) else null

    /**
     * What [BotRunBuilder.review] makes of [edit], one edit at a time: [EditDecision.Save] with no review,
     * and [EditDecision.Stop] for a run that stopped while the edit waited, or that the review stops.
     */
    private suspend fun reviewed(content: PageContent, edit: Edit): EditDecision {
        val review = config.review ?: return EditDecision.Save
        return reviewing.withLock {
            if (stopped) return@withLock EditDecision.Stop
            review(content, edit).also { if (it == EditDecision.Stop) stopFor(StopReason.POLICY) }
        }
    }

    /**
     * [outcome], or what trying the page again gives when it was refused for an edit conflict and [retries]
     * tries are left. The page is read again for that, from the wiki and not a cache, since a cached copy is
     * the text that conflicted; a page deleted meanwhile keeps the conflict.
     */
    private suspend fun retried(ref: PageRef, outcome: PageOutcome, retries: Int): PageOutcome {
        if (retries == 0 || outcome !is PageOutcome.Refused || outcome.outcome !is EditOutcome.Conflict) {
            return outcome
        }
        val fresh = pages.freshContents(listOf(ref))[ref] ?: return outcome
        return decide(ref, fresh, retries - 1, claimed = true)
    }

    /** A page the source named that does not exist, offered to [BotRunBuilder.createMissing]. */
    private suspend fun create(ref: PageRef, create: suspend (PageRef) -> Edit?): PageOutcome {
        val edit = withContext(Dispatchers.Default) { create(ref) } ?: return PageOutcome.Missing(ref)
        val creation = edit.copy(createOnly = true)

        return when {
            config.dryRun -> PageOutcome.Pending(ref, creation, before = "")
            !claimEdit() -> notAttempted(ref)
            else -> save(ref, null, creation)
        }
    }

    /**
     * Records that the run must stop, if [error] means it must. A refusal from the server stops it, since
     * every request after that one would be refused the same way. A transport hiccup or an error about one
     * page is worth recording and moving on from.
     */
    private fun stopOn(error: WikiError) {
        val reason =
            when (error) {
                is WikiError.Auth -> StopReason.AUTH
                is WikiError.ReadOnly -> StopReason.READ_ONLY
                is WikiError.Configuration -> StopReason.CONFIGURATION
                is WikiError.Transport.Refused -> StopReason.REFUSED
                is WikiError.Transport,
                is WikiError.Api,
                is WikiError.Page -> null
            }
        reason?.let { stopFor(it) }
    }

    /** Records [reason] as why the run stopped, unless an earlier reason already did. */
    @OptIn(ExperimentalAtomicApi::class)
    private fun stopFor(reason: StopReason) {
        val _ = stopReason.compareAndSet(null, reason)
    }

    @OptIn(ExperimentalAtomicApi::class)
    private fun notAttempted(ref: PageRef): PageOutcome =
        PageOutcome.NotAttempted(ref, stopReason.load() ?: StopReason.POLICY)

    /**
     * Saves [edit], as an update to [content] or, with no content, as a page that must not exist yet.
     *
     * An update is sent with the revision it was computed from and with `nocreate`. The wiki merges an edit
     * to a page changed since with the change made in between if it can, and refuses it as a conflict if it
     * cannot; a page deleted since is refused, not recreated.
     *
     * The stop policy is asked once the write permit is held, and again by [BeforeWrite] right before each
     * attempt to send the edit, once the write throttle and any retries let it go. A run can last hours and
     * pages queue here behind the write throttle, and an administrator stopping the bot expects it to stop
     * within one edit. Whatever else has stopped the run since this page was picked up, such as a dead
     * session, stops it too. Reaching the cap on edits does not: the edits it already allowed still go, since
     * the page that went over the cap can get here before those within it.
     */
    @OptIn(ExperimentalAtomicApi::class)
    private suspend fun save(ref: PageRef, content: PageContent?, edit: Edit): PageOutcome {
        return writes.withPermit {
            if (stopReason.load() != null) return@withPermit notAttempted(ref)
            stopCheck(config.stopPolicy)?.let { reason ->
                stopFor(reason)
                return@withPermit notAttempted(ref)
            }

            var withheld: StopReason? = null
            val stillAllowed = BeforeWrite {
                withheld = stopCheck(config.stopPolicy)
                withheld == null
            }
            val outcome =
                try {
                    withContext(stillAllowed) {
                        pages.edit(ref) {
                            fill(edit)
                            if (content != null) {
                                baseRevision = content.revisionId
                                noCreate = !edit.createOnly
                            }
                        }
                    }
                } catch (_: WriteWithheld) {
                    stopFor(withheld ?: StopReason.POLICY)
                    return@withPermit notAttempted(ref)
                }

            when (outcome) {
                is EditOutcome.Saved ->
                    PageOutcome.Saved(
                        ref,
                        outcome.revision,
                        outcome.previousRevision ?: content?.revisionId,
                        edit,
                        content?.text.orEmpty(),
                    )
                is EditOutcome.NoChange -> PageOutcome.Unchanged(ref)
                is EditOutcome.Refused -> PageOutcome.Refused(ref, outcome)
            }
        }
    }

    /**
     * Counts one outcome, keeps it if it is a refusal or a failure, and hands it to `onOutcome`.
     *
     * The worker that finished the page calls this before moving on, so the page is reported before the next
     * save in its batch. The lock keeps `onOutcome` calls from overlapping.
     */
    private suspend fun record(outcome: PageOutcome) {
        lock.withLock {
            if (outcome !is PageOutcome.NotAttempted) processed++
            when (outcome) {
                is PageOutcome.Saved -> saved++
                is PageOutcome.Pending -> pending++
                is PageOutcome.Skipped,
                is PageOutcome.Missing -> skipped++
                is PageOutcome.Refused -> refused++
                is PageOutcome.Failed -> failed++
                is PageOutcome.NotAttempted -> notAttempted++
                is PageOutcome.Unchanged -> Unit
            }

            val wentWrong = outcome is PageOutcome.Refused || outcome is PageOutcome.Failed
            if (wentWrong && problems.size < BotReport.PROBLEM_LIMIT) {
                problems += outcome
            }

            config.progress?.record(outcome)
            config.flagReport?.record(outcome)
            config.onOutcome?.invoke(outcome)
            config.progress?.stepAsideIfBotRecorded(outcome)
        }
    }
}

/** Applies an [Edit]'s fields to a page edit. */
internal fun EditBuilder.fill(edit: Edit) {
    text = edit.text
    summary = edit.summary
    minor = edit.minor
    tags = edit.tags
    section = edit.section
    createOnly = edit.createOnly
}

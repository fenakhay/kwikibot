package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.BotPolicy
import com.fenakhay.kwikibot.bot.EditPermission
import com.fenakhay.kwikibot.bot.source.ContentPageSource
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.bot.source.chunked
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.EditBuilder
import com.fenakhay.kwikibot.client.service.KwikibotDsl
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.client.service.UserService
import com.fenakhay.kwikibot.model.RevisionId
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
import kotlin.time.Clock
import kotlin.time.Duration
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

/** The edit a bot decided to make to one page. */
public data class Edit(
    /** The new text: of the whole page, or of [section] when one is named. */
    val text: String,
    /** The edit summary, which is what a watchlist reader sees. */
    val summary: String,
    /** Whether to mark it minor. */
    val minor: Boolean = false,
    /**
     * Change tags to mark the edit with. Each must be one the wiki has defined for manual use, through
     * Special:Tags or `action=managetags`.
     */
    val tags: List<String> = emptyList(),
    /**
     * The section [text] replaces, by the index `RenderService.sections` reports, or `"new"` to add one with
     * the summary as its heading. `null`, the default, replaces the whole page.
     *
     * A section edit is always sent, since only the wiki can say whether it changes the page.
     */
    val section: String? = null,
    /**
     * Whether the page must not exist yet, so the edit is refused rather than overwriting one created in the
     * meantime. Set on every edit [BotRunBuilder.createMissing] makes.
     */
    val createOnly: Boolean = false,
)

/** Why a run stopped before it had worked through every page. */
public enum class StopReason {
    /**
     * The stop policy said to stop, as when someone edits the stop page, or the person reviewing the edits
     * said to; see [BotRunBuilder.review].
     */
    POLICY,

    /** The stop policy could not be checked, which a run treats as a stop. */
    POLICY_UNREACHABLE,

    /**
     * The wiki refused the account: logged out with the session beyond restoring, blocked, or lacking a
     * right.
     */
    AUTH,

    /** The wiki went read-only. */
    READ_ONLY,

    /** The wiki or the library is set up in a way the run cannot work with. */
    CONFIGURATION,

    /** The server refused the requests outright, as it does a blocked user agent or address. */
    REFUSED,
}

/** What became of one page in a run. */
public sealed interface PageOutcome {

    /** The page this outcome is about. */
    public val ref: PageRef

    /** The page did not exist. */
    public data class Missing(
        /** The page that was not there. */
        override val ref: PageRef
    ) : PageOutcome

    /** The bot chose not to edit this page, and said why. */
    public data class Skipped(
        /** The page left alone. */
        override val ref: PageRef,
        /** Why, which is what a run report is mostly made of. */
        val reason: String,
    ) : PageOutcome

    /** The bot produced text identical to what was already there. */
    public data class Unchanged(
        /** The page whose text the transform did not alter. */
        override val ref: PageRef
    ) : PageOutcome

    /** A dry run: the edit was computed but not sent. */
    public data class Pending(
        /** The page that would have been edited. */
        override val ref: PageRef,
        /** What would have been saved. */
        val edit: Edit,
        /** The text as it stands, so a caller can show the difference. Empty for a page not yet created. */
        val before: String,
        /**
         * The revision the edit was computed from, `null` for a page not yet created.
         *
         * Lets a reviewed dry run be saved later only if the page has not changed since.
         */
        val baseRevision: RevisionId? = null,
    ) : PageOutcome

    /** The edit was saved. */
    public data class Saved(
        /** The page edited. */
        override val ref: PageRef,
        /** The revision the edit produced. */
        val revision: RevisionId,
        /** The revision it replaced, `null` for a page the edit created. */
        val previousRevision: RevisionId? = null,
        /** What was saved, so a log can show it. */
        val edit: Edit? = null,
        /**
         * The text the edit replaced, so a log can show the difference. Empty for a page the edit created.
         */
        val before: String? = null,
    ) : PageOutcome

    /** The wiki refused the edit. */
    public data class Refused(
        /** The page the wiki would not accept. */
        override val ref: PageRef,
        /** What the wiki said, which distinguishes a conflict from a filter. */
        val outcome: EditOutcome.Refused,
    ) : PageOutcome

    /** Something went wrong that was not about this page's content. */
    public data class Failed(
        /** The page being handled when it went wrong. */
        override val ref: PageRef,
        /** What went wrong, which is not about the page's content. */
        val error: Throwable,
    ) : PageOutcome

    /**
     * The run stopped before this page was worked on.
     *
     * Only for pages already taken from the source when the run stopped. A stopped run asks the source for no
     * more, so a stopped sweep of a large category reports a handful of these, not one per page.
     */
    public data class NotAttempted(
        /** The page left as it was. */
        override val ref: PageRef,
        /** Why the run stopped. */
        val reason: StopReason,
    ) : PageOutcome
}

/**
 * What a run did.
 *
 * Counts rather than a list of every outcome: a category sweep is hundreds of thousands of pages, and one
 * object per page would grow with the run. `Pending` is the worst of them, holding the new text *and* the
 * old.
 *
 * A caller that wants every outcome takes [BotRunBuilder.onOutcome], which is given each one as it happens.
 */
public data class BotReport(
    /** How many pages were handled. */
    val processed: Int = 0,
    /** How many edits were saved. */
    val saved: Int = 0,
    /** How many edits were computed but not sent, which is every edit in a dry run. */
    val pending: Int = 0,
    /** How many were left alone, whether deliberately or because they did not exist. */
    val skipped: Int = 0,
    /** How many the wiki refused. */
    val refused: Int = 0,
    /** How many failed for a reason that was not about the page. */
    val failed: Int = 0,
    /**
     * The refusals and failures, up to [PROBLEM_LIMIT] of them.
     *
     * The counts above stay exact however many are kept here; [problemsTruncated] says when this list is not.
     */
    val problems: List<PageOutcome> = emptyList(),
    /** Whether the run ended early; [stopReason] says why. */
    val stopped: Boolean = false,
    /** How many pages taken from the source were not worked on because the run had stopped. */
    val notAttempted: Int = 0,
    /** Why the run stopped, or `null` if it did not. */
    val stopReason: StopReason? = null,
    /**
     * How many pages from the source were left out because a run into the same [BotRunBuilder.state] had
     * already finished them, when [BotRunBuilder.resume] is set. They are not in [processed].
     */
    @IntroducedAt("1.5.0") val resumed: Int = 0,
) {

    /** Whether there were more refusals and failures than [problems] holds. */
    val problemsTruncated: Boolean
        get() = refused + failed > problems.size

    /** Whether every page was handled without a refusal or a failure. */
    val clean: Boolean
        get() = refused == 0 && failed == 0

    override fun toString(): String =
        "processed=$processed saved=$saved pending=$pending skipped=$skipped " +
            "refused=$refused failed=$failed" +
            (if (resumed > 0) " resumed=$resumed" else "") +
            if (stopped) " (stopped early: ${stopReason?.name?.lowercase()}, $notAttempted not attempted)"
            else ""

    /** How many refusals and failures a report keeps. */
    public companion object {
        /** The cap on [problems]. */
        public const val PROBLEM_LIMIT: Int = 100
    }
}

/**
 * The check that decides whether the bot may keep writing.
 *
 * Fail-closed by design: a check that cannot be performed stops the run. A bot that keeps editing because its
 * emergency stop was unreachable is exactly the failure this prevents.
 */
public fun interface StopPolicy {

    /** Returns `true` when the bot may continue. Throwing is treated as "stop". */
    public suspend fun mayContinue(): Boolean

    /**
     * Fails if the policy already says stop, for a bot to call before it starts work.
     *
     * A run checks before every save on its own. This is for the work before a run, such as building a list
     * of pages or reading a dump, that a stopped bot should not do either.
     *
     * @throws IllegalStateException if the bot may not continue, or the policy could not be read.
     */
    public suspend fun check() {
        val allowed = runCatching {
            mayContinue()
        }
            .getOrElse { if (it is CancellationException) throw it else false }
        if (!allowed) throw IllegalStateException("the stop policy says the bot must not run")
    }

    /** The defaults a run uses when a caller sets nothing. */
    public companion object {
        /** No stop check. Only for dry runs and for wikis you own. */
        public val NONE: StopPolicy = StopPolicy { true }

        /**
         * Lets a bot go on only while every one of [policies] does, as when a bot has a limit of its own on
         * top of a stop page. The first to say stop, or to fail, decides.
         *
         * A [page] or a [newMessages] stop that comes more than once is asked once, so a stop page the bot
         * names and the command line names again costs one read and not two.
         */
        public fun allOf(vararg policies: StopPolicy): StopPolicy {
            val asked = mutableSetOf<WikiStop>()
            return AllOf(
                policies
                    .flatMap { if (it is AllOf) it.policies else listOf(it) }
                    .filter { it !is WikiStop || asked.add(it) }
            )
        }

        /**
         * Stops when a page on the wiki says anything other than `false`.
         *
         * The convention `User:MyBot/Stop` uses: an administrator empties or edits that page and the bot
         * halts within one edit. Read fresh every time, never from a response cache, which may be hours old.
         */
        public fun page(pages: PageService, ref: PageRef): StopPolicy = PageStop(pages, ref)

        /**
         * Stops when the bot's account has a talk-page message it has not seen, as many wikis' bot policies
         * ask: a message is how most people tell an operator something is wrong, and a bot that keeps editing
         * past one is a bot that gets blocked.
         *
         * Any new message counts, a newsletter's delivery as much as a complaint. Reading the talk page as
         * the bot's account, or `action=clearhasmsg`, clears it so the bot can run again; reading it as the
         * operator's own account does not. Asked fresh before every save, like [page], which costs one read
         * per edit.
         */
        public fun newMessages(users: UserService): StopPolicy = MessageStop(users)
    }
}

private val log = KotlinLogging.logger("com.fenakhay.kwikibot.bot.run.BotRun")

/** A stop that asks the wiki, which two policies asking it the same thing need ask only once. */
private sealed interface WikiStop : StopPolicy

/** What [StopPolicy.allOf] gives: every one of [policies] has to allow. */
private class AllOf(val policies: List<StopPolicy>) : StopPolicy {
    override suspend fun mayContinue(): Boolean = policies.all { it.mayContinue() }
}

/** What [StopPolicy.page] gives. Two of them on one page of one wiki are equal. */
private data class PageStop(val pages: PageService, val ref: PageRef) : WikiStop {
    override suspend fun mayContinue(): Boolean =
        pages.freshContents(listOf(ref))[ref]?.text?.trim().equals("false", ignoreCase = true)
}

/** What [StopPolicy.newMessages] gives. Two of them on one account's messages are equal. */
private data class MessageStop(val users: UserService) : WikiStop {
    override suspend fun mayContinue(): Boolean {
        val waiting = users.hasNewMessages()
        if (waiting) log.warn { "the bot's talk page has a new message, so the run stops" }
        return !waiting
    }
}

/**
 * How many pages a run with a progress but no total lists ahead of its work, so the total comes out early.
 */
private const val LIST_AHEAD = 5_000

/** Configures a run. */
@KwikibotDsl
public class BotRunBuilder internal constructor() {

    internal var source: Flow<PageRef>? = null
    internal var sourceText: Flow<PageContent>? = null
    internal var transform: (suspend (PageContent) -> Edit?)? = null
    internal var create: (suspend (PageRef) -> Edit?)? = null

    /**
     * Whether to compute edits without sending them.
     *
     * On by default. A bot that edits on its first run because someone forgot a flag is a bot that has
     * already made its mistakes.
     */
    public var dryRun: Boolean = true

    /**
     * How many pages, or batches of [readBatch] pages, to work on at once.
     *
     * This bounds the reads and, with them, the transforms: computing an edit runs on `Dispatchers.Default`
     * rather than on the thread the run was started from, so this many pages may genuinely be parsed at the
     * same moment on different cores.
     *
     * A transform that only reads its [PageContent] and returns an [Edit] needs nothing from you. One that
     * writes to something shared - a counter, a set of seen titles, a log - has to say so itself, because
     * nothing here serialises it.
     *
     * This is not how many requests go out at once. The client sends at most its
     * `HttpSettings.maxConcurrentRequests`, three by default as Wikimedia asks, reads, writes and stop checks
     * together; a page whose request finds no room waits for it while the others are worked on.
     */
    public var readConcurrency: Int = DEFAULT_READ_CONCURRENCY

    /**
     * How many pages to read per request.
     *
     * One by default, which asks the wiki for a page at a time. Raising it fetches that many together, and
     * for a run that reads far more pages than it edits the difference is the whole cost of the run: a sweep
     * of 283,000 entries is 5,660 requests at fifty rather than 283,000 at one. The account's own cap still
     * applies: [PageService.contents] splits a batch larger than the 500 titles an account with
     * `apihighlimits` may name, such as a bot, or the 50 any other may. This setting is about how many round
     * trips a run makes, not how large a request may be.
     *
     * A batch is fetched together, so a failure to fetch fails the batch rather than a page. Once fetched,
     * its pages are worked on side by side and each is reported when done, so outcomes arrive in the order
     * pages finish, not the order the source gave them.
     */
    public var readBatch: Int = 1

    /** How many edits to have in flight at once, within the client's limit on requests in flight. */
    public var writeConcurrency: Int = 1

    /**
     * Stop after this many pages.
     *
     * Applied to the source, so a capped run over a category of a million pages reads only what it needs
     * rather than listing the lot and discarding most of it.
     */
    public var limit: Int? = null

    /**
     * How many edits to save at most, or `null` for no cap. The run stops with [StopReason.POLICY] on
     * reaching it, and reports the pages it had in hand as not attempted.
     *
     * Not [limit], which caps pages read. A bot that reads a quarter of a million entries and edits a few
     * hundred of them wants this one. Each save is counted as it is sent, so pages worked on side by side
     * cannot pass it together, and a save the wiki refuses still counts.
     */
    public var maxEdits: Int? = null

    /**
     * How many times to try a page again when its save meets an edit conflict, or `0` to report the conflict
     * as [PageOutcome.Refused].
     *
     * A conflict is somebody saving the page between this run reading it and saving it, in a way the wiki
     * could not merge. Each try reads the page again and runs the exclusion check and the transform on what
     * it says now, so the transform can run more than once for one page, and a page given `{{nobots}}`
     * meanwhile is left alone. A try belongs to the same page: it counts once toward [maxEdits], and it asks
     * the stop policy and waits for the write permit as any save does.
     */
    public var conflictRetries: Int = DEFAULT_CONFLICT_RETRIES

    /** Checked before every save; see [StopPolicy]. */
    public var stopPolicy: StopPolicy = StopPolicy.NONE
        set(value) {
            field = value
            stopPolicyChosen = true
        }

    internal var stopPolicyChosen: Boolean = false
        private set

    /**
     * Whether to honour `{{nobots}}` and `{{bots}}`, and as which bot.
     *
     * Should be set. Wikis block bots that edit pages carrying `{{nobots}}`. [Wiki.botRun] sets it to
     * `BotPolicy(identity.name)` for you; `null` opts out. The builder itself does not know the account name,
     * so a run on bare pages has to be told.
     */
    public var exclusionPolicy: BotPolicy? = null

    /**
     * Leaves alone a page whose last edit is more recent than this, so the bot does not step into a dispute
     * or an edit war under way, nor undo what someone is still writing. `null`, the default, works on every
     * page.
     *
     * Read from the revision the run reads anyway, so it costs no request. A page read again after an edit
     * conflict is judged again, and someone has just edited it.
     */
    public var skipEditedWithin: Duration? = null
        set(value) {
            require(value == null || value.isPositive()) { "skipEditedWithin has to be longer than zero" }
            field = value
        }

    /**
     * Leaves alone a page whose last edit is by one of these accounts: the bot's own, so it does not pile a
     * second edit on its first, or another bot it should not follow. Names are matched as MediaWiki matches
     * them, whatever the case of the first letter and with `_` for a space.
     */
    public var skipLastEditedBy: Set<String> = emptySet()

    /** What [skipEditedWithin] measures from, which a test sets. */
    internal var clock: Clock = Clock.System

    /**
     * Asked about each edit before it is saved, to save it as it is or changed, leave the page, or stop the
     * run; [AskEachEdit] asks a person, as `--ask` does. A changed edit passes [guards] again. `null`, the
     * default, saves every edit.
     *
     * Only one edit is reviewed at a time, so its answer can rely on the ones before it, and a run stopped
     * while an edit waited for review does not ask about it. A dry run saves nothing, so asks nothing. An
     * edit computed again after an edit conflict is asked about again, since it is a different edit.
     */
    public var review: (suspend (PageContent, Edit) -> EditDecision)? = null

    /**
     * The checks an edit must pass before it is saved, or shown as pending in a dry run; [EditGuards.NONE],
     * the default, checks nothing. An edit a guard stops fails its page with [GuardTripped].
     */
    public var guards: EditGuards = EditGuards.NONE

    /** The names of the wiki's category namespace, which [Wiki.botRun] adds to the guards' own. */
    internal var categoryPrefixes: Set<String> = emptySet()

    /**
     * Called as each page finishes, for progress and logging. It runs before the next save in the page's
     * batch is sent, and two calls never overlap.
     */
    public var onOutcome: ((PageOutcome) -> Unit)? = null

    /**
     * Called once with the report when the run ends, a run stopped before it read anything included. Not
     * called when the run throws.
     */
    public var onFinished: ((BotReport) -> Unit)? = null

    /**
     * Shows how the run is going, as the common flags set it to unless `--no-progress` says not to: told of
     * each page as it finishes, of the pages a resumed run leaves out, and of the end, before [onOutcome] and
     * [onFinished] are. The run gives it [maxEdits] and, from [expectedPages] and [limit], its total. With no
     * total, the run lists up to 5,000 pages of its source ahead of its work, shows how many it has found,
     * `421/900+`, and takes their count for the total once the source ends.
     */
    public var progress: Progress? = null

    /**
     * How many pages the source will give, when the bot can tell, for [progress] to show as its total, cut to
     * [limit]. `sweep` sets it from a source that knows its size, as a category does.
     */
    public var expectedPages: Int? = null

    /**
     * The report `--report` asks for, told of each outcome before [onOutcome] and of the end of the run
     * before [onFinished], so a bot's own handlers do not take its place.
     */
    internal var flagReport: RunReport? = null

    /**
     * Where the run records each outcome as it happens, so it can be resumed; see [RunState].
     *
     * The run binds it to the wiki its pages are on, and throws `IllegalArgumentException` before reading a
     * page that is on another wiki than the one the state belongs to.
     */
    public var state: RunState? = null

    /**
     * Whether to carry on from where a run into the same [state] stopped.
     *
     * Pages it finished are skipped before they are read, and counted in [BotReport.resumed]. A page read at
     * the revision its outcome was decided on is left alone without running the transform. [limit] counts
     * only the pages left.
     */
    public var resume: Boolean = false

    /**
     * The version of the bot's logic the run's [state] is for, or `null` to take the state as it is.
     *
     * When the state was written under another version, its files are put aside before the run reads
     * anything, and the run starts from nothing, as [RunState] does with a version of its own. Change it when
     * the transform changes, so pins made by the old one do not leave pages unvisited. Needs [state].
     */
    public var stateVersion: String? = null

    /**
     * Whether to work through only the pages whose last outcome in a run into [state] was a failure or a
     * refusal, as [RunState.failedPages] lists them.
     *
     * Those pages are the run's source, so a run needs no other: one set with [source] does not read it, so a
     * bot that always names its source can be told to retry from the command line, and a source that never
     * ends does not keep the run going. A page retried and finished drops off the list. Needs [state].
     */
    public var retryFailures: Boolean = false

    /** The pages to work through. */
    public fun source(pages: Flow<PageRef>) {
        source = pages
        sourceText = null
    }

    /**
     * The pages to work through, each with the text it already holds, as a dump gives them.
     *
     * A dry run works on that text and reads nothing from the wiki, which is how a bot previews what it would
     * do over a whole dump without touching the wiki. A run that saves decides from that text first: a page
     * the transform would leave alone is left alone without a request, and only a page it would change is
     * read from the wiki, since an edit has to be computed from the text the wiki has now and a dump is days
     * old. The transform then runs again on that text, and the edit is saved only if it still applies. Over a
     * whole wiki's dump, that is the difference between reading every page and reading the few to edit; set
     * [recheckEveryPage] for a bot that has to read every page all the same.
     */
    public fun sourceWithText(pages: Flow<PageContent>) {
        source = pages.map { it.ref }
        sourceText = pages
        sourceVersion = null
    }

    /**
     * Whether a run that saves reads every page of a source with text from the wiki, rather than only those
     * the source's text says it would change; see [sourceWithText]. For a bot whose decision depends on more
     * than the page's own text, such as on other pages or on the time.
     */
    public var recheckEveryPage: Boolean = false

    /** The release a source with text reads, which names the run's state when nothing else does. */
    internal var sourceVersion: String? = null

    /**
     * Whether the run decides from the text a source gives: a dry run always, one that saves unless told not
     * to.
     */
    internal val readsSourceText: Boolean
        get() = dryRun || !recheckEveryPage

    /**
     * The version to keep [state] under: the run's own, or else its source's, unless the state was given one.
     */
    internal fun versionFor(state: RunState): String? =
        stateVersion ?: sourceVersion?.takeIf { state.givenVersion == null }

    /**
     * The pages [pages] gives on [wiki] to work through, with their text where it holds it, as a
     * [ContentPageSource] such as [PageSource.dump] does; see [sourceWithText].
     */
    public fun source(pages: PageSource, wiki: Wiki) {
        if (pages is ContentPageSource) {
            sourceWithText(pages.contents(wiki))
            sourceVersion = pages.version(wiki)
        } else {
            source(pages.pages(wiki))
        }
    }

    /**
     * Computes the edit for one page, or returns `null` to leave it alone.
     *
     * Returning `null` is the normal way to skip: most pages a bot looks at need nothing done.
     *
     * Runs on `Dispatchers.Default`, up to [readConcurrency] pages at a time, so this may be called on
     * several threads at once. Anything it shares with itself needs its own protection.
     *
     * An [IllegalArgumentException] or [IllegalStateException] it throws, as an edit the wikitext refuses
     * throws, fails that page alone: the run records it as [PageOutcome.Failed] and goes on to the next.
     */
    public fun transform(block: suspend (PageContent) -> Edit?) {
        transform = block
    }

    /**
     * Computes the page to create where the source names one that does not exist, or returns `null` to leave
     * it missing.
     *
     * Without this, a missing page is reported as [PageOutcome.Missing]. An edit to an existing page is sent
     * so that the wiki refuses it if the page was deleted after it was read. An edit from here is the
     * reverse: the wiki refuses it if somebody created the page in the meantime.
     */
    public fun createMissing(block: suspend (PageRef) -> Edit?) {
        create = block
    }

    /** Skips a page with a reason, which is recorded in the report. */
    public fun skip(reason: String): Nothing = throw skipPage(reason)

    internal companion object {
        const val DEFAULT_READ_CONCURRENCY = 4
        const val DEFAULT_CONFLICT_RETRIES = 2
    }
}

/** Thrown by [BotRunBuilder.skip] to abandon one page with a reason. */
internal open class SkipPage(val reason: String) : Exception(reason)

/**
 * A [SkipPage] for [reason], without a stack trace where the platform lets one be left out. A skip is how a
 * transform ends, not a failure, so nothing reads its trace, and a sweep makes one for most of its pages.
 */
internal expect fun skipPage(reason: String): SkipPage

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

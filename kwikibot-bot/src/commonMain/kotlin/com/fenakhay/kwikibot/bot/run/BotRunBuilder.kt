package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.BotPolicy
import com.fenakhay.kwikibot.bot.source.ContentPageSource
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.KwikibotDsl
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

/**
 * A [SkipPage] for [reason], without a stack trace where the platform lets one be left out. A skip is how a
 * transform ends, not a failure, so nothing reads its trace, and a sweep makes one for most of its pages.
 */
internal expect fun skipPage(reason: String): SkipPage

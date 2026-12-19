package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.KwikibotDsl
import com.fenakhay.kwikibot.model.page.PageRef
import kotlinx.coroutines.flow.Flow

/** What an [actionRun] works through and how: its source, its action, and the limits on it. */
@KwikibotDsl
public class ActionRunBuilder internal constructor() {
    internal var source: Flow<PageRef>? = null
    internal var plan: (suspend (PageRef) -> PlannedAction?)? = null
    internal var stopPolicyChosen: Boolean = false

    /** Whether to list what the run would do and do none of it. On by default, as for an edit run. */
    public var dryRun: Boolean = true

    /**
     * How many pages to plan and act on at once. One, the default, works through them in order and takes no
     * page after the run stops; more overlap pages that wait on the wiki.
     */
    public var concurrency: Int = 1

    /** How many pages to take from the source at most. */
    public var limit: Int? = null

    /**
     * How many actions to do at most. The run stops once it reaches them, and the pages left are not
     * attempted. A dry run lists every action, since it does none.
     */
    public var maxActions: Int? = null

    /** What is asked before each action, and again right before each request that writes. */
    public var stopPolicy: StopPolicy = StopPolicy.NONE
        set(value) {
            field = value
            stopPolicyChosen = true
        }

    /** Who decides on each action before it is done, one at a time; [AskEachAction] asks a person. */
    public var review: (suspend (PageRef, PlannedAction) -> ActionDecision)? = null

    /** Told of each page's outcome as it happens, one at a time. */
    public var onOutcome: ((ActionOutcome) -> Unit)? = null

    /** Told of the report once the run ends. */
    public var onFinished: ((ActionReport) -> Unit)? = null

    /** Where to show the run's progress, or `null` for nowhere. */
    public var progress: Progress? = null

    /** How many pages the source will give, when known, for [progress]. */
    public var expectedPages: Int? = null

    /**
     * Where the run records what it has done, so it can be resumed or its failures retried. An action done
     * finishes its page; nothing is recorded for [undoRun].
     */
    public var state: RunState? = null

    /** Whether to pass by the pages a run into [state] finished. */
    public var resume: Boolean = false

    /** The version of the run's logic [state] is for; see [RunState]. */
    public var stateVersion: String? = null

    /** Whether to work through only the pages that failed in runs into [state], in place of the source. */
    public var retryFailures: Boolean = false

    /** The pages to work through. */
    public fun source(pages: Flow<PageRef>) {
        source = pages
    }

    /** The pages [pages] gives on [wiki]. An action needs no page text, so a dump's is not read. */
    public fun source(pages: PageSource, wiki: Wiki) {
        source = pages.pages(wiki)
    }

    /**
     * Plans the action for one page, or returns `null` to leave it alone. Runs where the run runs, since
     * planning an action is usually asking the wiki something.
     */
    public fun act(block: suspend (PageRef) -> PlannedAction?) {
        plan = block
    }

    /** Leaves the page being planned or acted on alone, for [reason]. */
    public fun skip(reason: String): Nothing = throw skipPage(reason)
}

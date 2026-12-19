/** Everything a run can be told, as `Wiki.botRun` takes it. */
@JsExport
public external interface BotRunOptions {
    /** The pages to work through. */
    public val source: PageSource

    /**
     * Computes the edit for one page, or returns `null` to leave it alone, and may return a promise of
     * either. `skipPage` leaves it alone with a reason, which the outcome records. Throwing anything else
     * stops the run, which rejects with that error.
     */
    public val transform: (page: Page) -> Awaitable<PageEdit?>

    /**
     * Computes the page to create where the source names one that does not exist, or returns `null` to leave
     * it missing, and may return a promise of either. A missing page is reported as `"missing"` unless given.
     */
    public val createMissing: ((title: String) -> Awaitable<PageEdit?>)?

    /** Whether to compute edits without sending them; `true` unless given. */
    public val dryRun: Boolean?

    /** How many pages, or batches of [readBatch] pages, to work on at once; 4 unless given. */
    public val readConcurrency: Int?

    /** How many pages to read per request; 1 unless given. */
    public val readBatch: Int?

    /** How many edits to have in flight at once; 1 unless given. */
    public val writeConcurrency: Int?

    /** Stops after this many pages, read from the source only as far as that. */
    public val limit: Int?

    /**
     * How many edits to save at most. The run stops with `"policy"` on reaching it. A save the wiki refuses
     * still counts.
     */
    public val maxEdits: Int?

    /**
     * How many times to try a page again when its save meets an edit conflict, reading it again and running
     * the exclusion check and the transform on what it says now, so the transform can run more than once for
     * a page. Two unless given; `0` reports the conflict as a refusal.
     */
    public val conflictRetries: Int?

    /**
     * Checked before every save and before a saving run starts. Unless given, the wiki cannot stop the run,
     * and one that saves logs a warning saying so.
     */
    public val stopPolicy: StopPolicy?

    /**
     * Whether to honour `{{nobots}}` and `{{bots}}`, and as which bot. As this account unless given; `null`
     * opts out.
     */
    public val exclusionPolicy: BotPolicy?

    /**
     * Called as each page finishes, and two calls never overlap. What it returns is not waited for: the run
     * goes on at once, so a promise it returns runs beside the run. Throwing stops the run.
     */
    public val onOutcome: ((outcome: PageOutcome) -> Unit)?

    /**
     * Called once with the report when the run ends, a run stopped before it read anything included. What it
     * returns is not waited for. Throwing rejects the run's promise.
     */
    public val onFinished: ((report: BotReport) -> Unit)?

    /** Where the run records each outcome as it happens, so it can be resumed. */
    public val state: RunState?

    /** Whether to carry on from where a run into the same [state] stopped; not unless given. */
    public val resume: Boolean?

    /**
     * The version of the bot's logic [state] is for. A state written under another version is put aside,
     * never deleted, and the run starts from nothing. Needs [state].
     */
    public val stateVersion: String?

    /**
     * Whether to work through only the pages whose last outcome in a run into [state] was a failure or a
     * refusal; not unless given. Those are the run's pages, and [source] is not read, so `EMPTY_PAGE_SOURCE`
     * will do. Needs [state].
     */
    public val retryFailures: Boolean?

    /**
     * Flags that set whether the run saves, how far it goes, its stop page and its state. What this object
     * sets itself comes after them, and wins.
     */
    public val common: CommonOptions?

    /**
     * A configuration whose `[run]` section sets the run's concurrency and batch. What this object sets
     * itself comes after it, and wins.
     */
    public val config: BotConfig?
}

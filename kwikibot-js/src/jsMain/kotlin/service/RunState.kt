import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.bot.run.RunState as ClientRunState
import kotlin.js.Promise
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import kotlinx.io.files.Path

/**
 * What a run has done, kept on disk as it happens, so a run that stops halfway can carry on where it left
 * off. Three files in [directory], `finished.tsv`, `pins.tsv` and `saves.jsonl`, each flushed as each page
 * finishes. Set on a run with `state`, and read back by setting `resume`. Pages are keyed by title, so one
 * directory belongs to one wiki.
 *
 * A fourth, `failures.tsv`, keeps the pages that failed or were refused, for `retryFailures` to work through
 * again. `state.json` names the wiki the first run into the directory was on, and a run on another is
 * refused. A run's `stateVersion` puts the files aside when they were written under another version.
 *
 * Works in Node only: in a browser, which has no filesystem, making one throws.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public class RunState(
    /** Where the files are kept. Created if it does not exist. */
    public val directory: String
) {
    init {
        requireFileSystem("a run's state")
    }

    internal val state: ClientRunState = ClientRunState(Path(directory))

    /** How many pages earlier runs into this directory finished. */
    public fun finishedCount(): Promise<Int> = GlobalScope.promise { state.finishedCount() }

    /** Whether a run into this directory already finished page [title] of [wiki]. */
    public fun isFinished(wiki: Wiki, title: String): Promise<Boolean> = GlobalScope.promise {
        state.isFinished(wiki.wiki.ref(title))
    }

    /** The revision the outcome of page [title] of [wiki] was last decided on, or `null` if it never was. */
    public fun pin(wiki: Wiki, title: String): Promise<Double?> = GlobalScope.promise {
        state.pin(wiki.wiki.ref(title))?.value?.toDouble()
    }

    /**
     * The titles of the pages of [wiki] whose last outcome in a run into this directory was a failure or a
     * refusal, oldest first, as `retryFailures` works through them.
     */
    public fun failedPages(wiki: Wiki): Promise<Array<String>> = GlobalScope.promise {
        state.failedPages().map { wiki.wiki.titleOf(it) }.toTypedArray()
    }

    /**
     * Records [outcome], decided on [revision] of the page. Saved edits pin the revision they made. A run
     * does this itself; this is for a bot with a loop of its own.
     *
     * Throws for a page on another wiki than the one this directory belongs to.
     */
    public fun record(outcome: PageOutcome, revision: Double? = null): Promise<Unit> =
        GlobalScope.promiseVoid {
            state.record(outcome.outcome, revision?.let(::revisionIdOf))
        }

    /** Closes the files, once the run that records into them is over. */
    public fun close() {
        state.close()
    }
}

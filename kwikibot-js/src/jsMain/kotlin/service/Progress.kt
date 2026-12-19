import com.fenakhay.kwikibot.bot.run.Progress as ClientProgress

/**
 * A one-line progress display, rewritten in place, on standard error so a run's diffs can be piped somewhere
 * while it stays on the terminal. Redrawn at most five times a second. Hand each outcome to [record], and
 * call [finish] when the run is over.
 */
@JsExport
public class Progress internal constructor(private val progress: ClientProgress) {

    /** Counts [outcome], and redraws the line if it has not been drawn for a moment. */
    public fun record(outcome: PageOutcome) {
        progress.record(outcome.outcome)
    }

    /** Writes the final line and moves to the next, so later output starts cleanly. */
    public fun finish() {
        progress.finish()
    }

    /**
     * Writes the final line with what only [report] knows, the pages a resumed run left out as already done,
     * and moves to the next. In place of [finish], as a run's `onFinished`.
     */
    public fun finishWith(report: BotReport) {
        progress.finish(report.report)
    }
}

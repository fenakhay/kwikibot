import com.fenakhay.kwikibot.bot.run.RunLog as ClientRunLog

/**
 * Writes what a run did as it happens: the diffs, to see what the bot changed or would change, and the skips,
 * to see what it left alone and why. Flushed as they are written, so a run that is interrupted still leaves a
 * usable record.
 */
@JsExport
public class RunLog internal constructor(private val log: ClientRunLog) {

    /** Writes what [outcome] calls for: a diff for an edit, a record for a page left alone. */
    public fun record(outcome: PageOutcome) {
        log.record(outcome.outcome)
    }
}

import com.fenakhay.kwikibot.bot.run.RunReport as ClientRunReport
import kotlinx.io.files.Path

/**
 * A report of what a run did or would do, for people to read before they let a bot save, as a bot-approval
 * request asks for its trial edits: the run's counts, the pages edited or to be edited with their summaries,
 * a diff of each up to `maxDiffs`, and the pages left alone, refused and failed with why.
 *
 * Pages are in the order of their titles, so two runs over the same pages give the same report. Every title,
 * summary and reason is shown as plain text in each format. Hand each outcome to [record] and the report to
 * [finish]; [text] renders it and [write] saves it. Nothing is ever posted to a wiki.
 */
@JsExport
public class RunReporter internal constructor(private val report: ClientRunReport) {

    /** Adds [outcome] to the report. */
    public fun record(outcome: PageOutcome) {
        report.record(outcome.outcome)
    }

    /** Takes the counts from [report], which knows what the outcomes do not, as a run's `onFinished`. */
    public fun finish(report: BotReport) {
        this.report.finish(report.report)
    }

    /** The report as it stands, in its format. */
    public fun text(): String = report.text()

    /** Writes the report as it stands to the file at [path], replacing what it holds. Node only. */
    public fun write(path: String) {
        requireFileSystem("a report file")
        report.write(Path(path))
    }
}

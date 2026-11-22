import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.bot.run.ReportFormat as ClientReportFormat
import com.fenakhay.kwikibot.bot.run.RunReport as ClientRunReport
import kotlinx.io.files.Path

/** What a report of a run is written in, and how much of it shows. */
@JsExport
public external interface RunReportOptions {
    /**
     * The markup to write: `"wikitext"` to save on a wiki page, `"markdown"` for an issue or a pull request,
     * `"html"` for one file to open in a browser.
     */
    public val format: ReportFormat

    /** How many pages to show a diff for at most, the rest listed by title; 50 unless given. */
    public val maxDiffs: Int?

    /** How many unchanged lines to show either side of a change in a diff; 3 unless given. */
    public val context: Int?

    /** The report's heading, as plain text; `"Run report"` unless given. */
    public val title: String?

    /** The wiki's namespaces, for naming pages the way it does; the canonical English ones unless given. */
    public val namespaces: Namespaces?
}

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

/**
 * Makes a report written as [options] says. Not the `RunReport` that `wiki.run` answers with, which is counts
 * alone.
 *
 * @throws IllegalArgumentException when the format is not one there is, or `maxDiffs` or `context` is below
 *   zero.
 */
@JsExport
public fun createRunReport(options: RunReportOptions): RunReporter =
    RunReporter(
        ClientRunReport(
            enumArgument<ClientReportFormat>("format", options.format.unsafeCast<String>()),
            options.maxDiffs ?: ClientRunReport.DEFAULT_MAX_DIFFS,
            options.context ?: Diffs.DEFAULT_CONTEXT,
            options.title,
            options.namespaces?.namespaces,
        )
    )

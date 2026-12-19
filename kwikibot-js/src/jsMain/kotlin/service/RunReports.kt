import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.bot.run.ReportFormat as ClientReportFormat
import com.fenakhay.kwikibot.bot.run.RunReport as ClientRunReport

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

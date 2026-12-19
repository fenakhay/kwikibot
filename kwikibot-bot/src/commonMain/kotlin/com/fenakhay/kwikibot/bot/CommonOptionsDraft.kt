package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.EditGuards
import com.fenakhay.kwikibot.bot.run.ReportFormat
import kotlin.time.Duration
import kotlinx.io.files.Path

/**
 * [CommonOptions] being filled in, as a form fills them, which may break the rules the options keep until it
 * is done. [problems] says what is wrong, an option at a time and in words that name no flag, without
 * throwing; [toOptions] makes the options once nothing is.
 *
 * Every property is the [CommonOptions] property of the same name, with the same default. Paths are only
 * names here: nothing is read or written, and a report's is looked at only for the format its name says.
 *
 * ```
 * val draft = CommonOptionsDraft().apply { resume = true }
 * draft.problems().single().needs // [STATE]
 * ```
 */
public class CommonOptionsDraft() {
    /** [CommonOptions.save]. */
    public var save: Boolean = false

    /** [CommonOptions.limit]. */
    public var limit: Int? = null

    /** [CommonOptions.diffLog]. */
    public var diffLog: Path? = null

    /** [CommonOptions.skipLog]. */
    public var skipLog: Path? = null

    /** [CommonOptions.stopPage]. */
    public var stopPage: String? = null

    /** [CommonOptions.readDelay]. */
    public var readDelay: Duration? = null

    /** [CommonOptions.writeDelay]. */
    public var writeDelay: Duration? = null

    /** [CommonOptions.httpConnections]. */
    public var httpConnections: Int? = null

    /** [CommonOptions.contact]. */
    public var contact: String? = null

    /** [CommonOptions.state]. */
    public var state: Path? = null

    /** [CommonOptions.resume]. */
    public var resume: Boolean = false

    /** [CommonOptions.trial]. */
    public var trial: Boolean = false

    /** [CommonOptions.stateVersion]. */
    public var stateVersion: String? = null

    /** [CommonOptions.retryFailures]. */
    public var retryFailures: Boolean = false

    /** [CommonOptions.report]. */
    public var report: Path? = null

    /** [CommonOptions.reportFormat]. */
    public var reportFormat: ReportFormat? = null

    /** [CommonOptions.ask]. */
    public var ask: Boolean = false

    /** [CommonOptions.guards]. */
    public var guards: EditGuards? = null

    /** [CommonOptions.progress]. */
    public var progress: Boolean = true

    /** [CommonOptions.stopOnMessage]. */
    public var stopOnMessage: Boolean = false

    /** [CommonOptions.skipEditedWithin]. */
    public var skipEditedWithin: Duration? = null

    /** [CommonOptions.skipLastEditors]. */
    public var skipLastEditors: Set<String> = emptySet()

    /** A draft holding [options], to change. */
    public constructor(options: CommonOptions) : this() {
        save = options.save
        limit = options.limit
        diffLog = options.diffLog
        skipLog = options.skipLog
        stopPage = options.stopPage
        readDelay = options.readDelay
        writeDelay = options.writeDelay
        httpConnections = options.httpConnections
        contact = options.contact
        state = options.state
        resume = options.resume
        trial = options.trial
        stateVersion = options.stateVersion
        retryFailures = options.retryFailures
        report = options.report
        reportFormat = options.reportFormat
        ask = options.ask
        guards = options.guards
        progress = options.progress
        stopOnMessage = options.stopOnMessage
        skipEditedWithin = options.skipEditedWithin
        skipLastEditors = options.skipLastEditors
    }

    /**
     * What is wrong with the draft, in the order the options are checked, or nothing when it can become
     * options. Besides what [CommonOptions] refuses, a limit or a number of connections below one is a
     * problem here, as the command line refuses it.
     */
    public fun problems(): List<OptionProblem> = OptionRules.problems(facts())

    /**
     * The options the draft holds.
     *
     * @throws IllegalArgumentException with the message [CommonOptions] has always given, when the draft
     *   breaks a rule the options keep.
     */
    public fun toOptions(): CommonOptions =
        CommonOptions(
            save = save,
            limit = limit,
            diffLog = diffLog,
            skipLog = skipLog,
            stopPage = stopPage,
            readDelay = readDelay,
            writeDelay = writeDelay,
            httpConnections = httpConnections,
            contact = contact,
            state = state,
            resume = resume,
            trial = trial,
            stateVersion = stateVersion,
            retryFailures = retryFailures,
            report = report,
            reportFormat = reportFormat,
            ask = ask,
            guards = guards,
            progress = progress,
            stopOnMessage = stopOnMessage,
            skipEditedWithin = skipEditedWithin,
            skipLastEditors = skipLastEditors,
        )

    private fun facts(): OptionRules.Facts =
        OptionRules.Facts(
            save = save,
            limit = limit,
            httpConnections = httpConnections,
            hasState = state != null,
            resume = resume,
            trial = trial,
            hasStateVersion = stateVersion != null,
            retryFailures = retryFailures,
            reportName = report?.name,
            reportFormat = reportFormat,
            ask = ask,
            skipEditedWithin = skipEditedWithin,
        )
}

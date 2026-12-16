package com.fenakhay.kwikibot.bindings.bot

import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.run.ReportFormat
import kotlin.time.Duration
import kotlinx.io.files.Path

/**
 * The flags every bot takes, as a binding builds them: a dry run that does not resume, is not a trial, does
 * not retry only failures, does not ask and does not stop for talk-page messages, unless told; everything
 * else unset unless given.
 */
@Suppress("LongParameterList")
public fun commonOptionsOf(
    save: Boolean? = null,
    limit: Int? = null,
    diffLog: Path? = null,
    skipLog: Path? = null,
    stopPage: String? = null,
    readDelay: Duration? = null,
    writeDelay: Duration? = null,
    httpConnections: Int? = null,
    contact: String? = null,
    state: Path? = null,
    resume: Boolean? = null,
    trial: Boolean? = null,
    stateVersion: String? = null,
    retryFailures: Boolean? = null,
    report: Path? = null,
    reportFormat: ReportFormat? = null,
    ask: Boolean? = null,
    stopOnMessage: Boolean? = null,
    skipEditedWithin: Duration? = null,
    skipLastEditors: Collection<String>? = null,
): CommonOptions =
    CommonOptions(
        save ?: false,
        limit,
        diffLog,
        skipLog,
        stopPage,
        readDelay,
        writeDelay,
        httpConnections,
        contact,
        state,
        resume ?: false,
        trial ?: false,
        stateVersion,
        retryFailures ?: false,
        report,
        reportFormat,
        ask ?: false,
        stopOnMessage = stopOnMessage ?: false,
        skipEditedWithin = skipEditedWithin,
        skipLastEditors = skipLastEditors?.toSet().orEmpty(),
    )

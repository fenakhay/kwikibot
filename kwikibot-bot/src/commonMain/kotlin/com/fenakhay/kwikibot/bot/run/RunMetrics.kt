package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.net.metrics.Metrics

/**
 * A [BotRunBuilder.onOutcome] that counts a run's pages into this registry as they finish:
 * - `kwikibot_pages_total{outcome}`, each page, by `missing`, `skipped`, `unchanged`, `pending`, `saved`,
 *   `refused`, `failed` or `not-attempted`;
 * - `kwikibot_edits_total`, each edit saved.
 *
 * One handler may serve any number of runs. Why a run stopped is counted by [finished].
 */
public fun Metrics.outcomes(): (PageOutcome) -> Unit = { outcome ->
    count("kwikibot_pages_total", "outcome" to outcome.label())
    if (outcome is PageOutcome.Saved) count("kwikibot_edits_total")
}

/**
 * A [BotRunBuilder.onFinished] that counts `kwikibot_run_stops_total{reason}` into this registry: each run
 * that stopped early, by `policy`, `policy-unreachable`, `auth`, `read-only`, `configuration` or `refused`,
 * as [StopReason] has them. A run stopped before it read anything is counted too, since it has a report
 * though it has no pages.
 *
 * Also counts `kwikibot_pages_total{outcome="resumed"}`, the pages a resumed run left out as already done,
 * which [outcomes] never sees, since they have no outcome of their own.
 */
public fun Metrics.finished(): (BotReport) -> Unit = { report ->
    report.stopReason?.let {
        count("kwikibot_run_stops_total", "reason" to it.name.lowercase().replace('_', '-'))
    }
    if (report.resumed > 0) {
        count("kwikibot_pages_total", "outcome" to "resumed", by = report.resumed.toDouble())
    }
}

private fun PageOutcome.label(): String =
    when (this) {
        is PageOutcome.Missing -> "missing"
        is PageOutcome.Skipped -> "skipped"
        is PageOutcome.Unchanged -> "unchanged"
        is PageOutcome.Pending -> "pending"
        is PageOutcome.Saved -> "saved"
        is PageOutcome.Refused -> "refused"
        is PageOutcome.Failed -> "failed"
        is PageOutcome.NotAttempted -> "not-attempted"
    }

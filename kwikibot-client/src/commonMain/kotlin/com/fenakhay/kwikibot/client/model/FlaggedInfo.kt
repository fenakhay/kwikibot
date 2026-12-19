package com.fenakhay.kwikibot.client.model

import kotlin.time.Instant

/**
 * What a wiki running FlaggedRevs says about a page's reviewed state.
 *
 * On a wiki with pending changes, readers are shown the last reviewed revision rather than the newest one. A
 * bot that has just edited such a page has not necessarily changed what anybody sees, and needs this to know
 * the difference.
 */
public data class FlaggedInfo(
    /** The revision readers are shown, which lags the newest while changes are pending. */
    val stableRevisionId: Long,
    /** The review level, as the wiki configures them. */
    val level: Int = 0,
    /** The level as the wiki names it: `stable`, `quality`. */
    val levelText: String? = null,
    /** When the oldest unreviewed edit was made, or `null` if nothing is pending. */
    val pendingSince: Instant? = null,
) {
    /** Whether edits are waiting for review, so the newest revision is not the one shown. */
    val hasPendingChanges: Boolean
        get() = pendingSince != null
}

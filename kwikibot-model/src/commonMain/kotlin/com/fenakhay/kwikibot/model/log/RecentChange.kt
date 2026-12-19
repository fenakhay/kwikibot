package com.fenakhay.kwikibot.model.log

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.time.Instant

/**
 * One entry from recent changes.
 *
 * Recent changes mixes edits, page creations and log entries in one stream, which is why the revision and the
 * log entry are both nullable: an entry has one or the other, never both.
 */
public data class RecentChange(
    /** The recent-changes id, which orders the stream. */
    val id: Long,
    /** `edit`, `new`, `log`, `categorize`, `external`. */
    val type: String,
    /** The page changed, or `null` where the entry has been suppressed. */
    val page: PageRef?,
    /** Who changed it, or `null` where that has been suppressed. */
    val user: String?,
    /** When the change happened. */
    val timestamp: Instant,
    /** The edit summary or log reason, or `null` where suppressed. */
    val comment: String?,
    /** The revision the change produced, absent on a log entry. */
    val revisionId: RevisionId? = null,
    /** The revision it was made from, absent on a page creation and on a log entry. */
    val previousRevisionId: RevisionId? = null,
    /** How many bytes the page gained, negative for a removal. */
    val sizeChange: Int = 0,
    /** Whether the editor marked it minor. */
    val isMinor: Boolean = false,
    /** Whether it was flagged a bot edit, and so hidden from the default view. */
    val isBot: Boolean = false,
    /** Whether the edit created the page. */
    val isNew: Boolean = false,
    /**
     * Whether somebody has reviewed it.
     *
     * Also false where that is not known, which [patrolled] tells apart.
     */
    val isPatrolled: Boolean = false,
    /** The log entry, when this stream position is a log action rather than an edit. */
    val logEvent: LogEvent? = null,
    /** Change tags on the entry. */
    val tags: List<String> = emptyList(),
    /**
     * Whether somebody has reviewed it, or `null` where the wiki did not say.
     *
     * MediaWiki reports it only to a session with the `patrol` or `patrolmarks` right, and only on a wiki
     * that patrols. Elsewhere this is `null` while [isPatrolled] is false.
     */
    val patrolled: Boolean? = null,
) {
    /** Whether this entry is a log action rather than an edit. */
    val isLogEntry: Boolean
        get() = logEvent != null
}

package com.fenakhay.kwikibot.model.log

import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.time.Instant

/**
 * One entry from a wiki log: a block, a move, a deletion, an upload.
 *
 * Shared fields are on the entry; the type-specific ones are a sealed [LogDetails] beside it. Composition
 * rather than a subclass per log type, so reading a log needs no downcast and an unmodelled type still
 * arrives with its fields intact.
 */
public data class LogEvent(
    /** The entry's own id, which orders the log and never repeats. */
    val id: Long,
    /** The log this entry belongs to: `block`, `move`, `delete`, `upload`, `newusers`. */
    val type: String,
    /** What was done: `block`, `reblock`, `move_redir`, `revision`, `overwrite`. */
    val action: String,
    /**
     * The page the entry is about, or `null` if it was hidden.
     *
     * Log entries can be suppressed field by field, so an absent page is a fact about the entry rather than a
     * decoding failure.
     */
    val page: PageRef?,
    /** Who performed the action, or `null` if hidden. */
    val user: String?,
    /** When the action was taken. */
    val timestamp: Instant,
    /** The reason given, or `null` if hidden. */
    val comment: String?,
    /** Change tags on the entry, which is how filtered log queries find it. */
    val tags: List<String> = emptyList(),
    /** The fields particular to this kind of entry, or [LogDetails.None] if it has none. */
    val details: LogDetails = LogDetails.None,
) {
    /** Whether any part of this entry was hidden by log suppression. */
    val isSuppressed: Boolean
        get() = page == null || user == null || comment == null
}

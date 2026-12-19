package com.fenakhay.kwikibot.model.page

import com.fenakhay.kwikibot.model.RevisionId
import kotlin.time.Instant

/** One revision of a page, without its content. */
public data class Revision(
    /** The revision's own id, which is stable and never reused. */
    val id: RevisionId,
    /** The revision this one was made from, absent for the page's first revision. */
    val parentId: RevisionId? = null,
    /** When the edit was saved. */
    val timestamp: Instant,
    /** Who made it, or `null` when revision deletion has hidden the author. */
    val user: String? = null,
    /** The edit summary, or `null` when revision deletion has hidden it. */
    val comment: String? = null,
    /** Whether the editor marked it minor, which is a claim rather than a measurement. */
    val isMinor: Boolean = false,
    /** Whether it was flagged as a bot edit, and so hidden from default recent-changes views. */
    val isBot: Boolean = false,
    /** The page size in bytes after the edit. Compare with the parent's to get the change. */
    val size: Int = 0,
    /** The content hash, which is how two revisions are known to be identical without reading them. */
    val sha1: String? = null,
    /** The change tags on the edit, such as `mw-reverted` or `mobile edit`. */
    val tags: List<String> = emptyList(),
) {
    /**
     * Whether the author was hidden by revision deletion.
     *
     * MediaWiki omits the field entirely in that case, so an absent user is the signal.
     */
    val isUserHidden: Boolean
        get() = user == null

    /** Whether the edit summary was hidden by revision deletion. */
    val isCommentHidden: Boolean
        get() = comment == null
}

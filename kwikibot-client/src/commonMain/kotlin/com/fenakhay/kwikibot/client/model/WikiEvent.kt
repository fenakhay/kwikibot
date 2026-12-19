package com.fenakhay.kwikibot.client.model

import kotlin.time.Instant

/**
 * One change, as the public event stream reports it.
 *
 * Wikimedia's stream carries every wiki at once, which is why [wiki] is on every event: a bot watching one
 * project has to filter, and filtering on the wrong field means acting on another wiki's edits.
 */
public data class WikiEvent(
    /** The database name of the wiki it happened on: `enwiktionary`. */
    val wiki: String,
    /** `edit`, `new`, `log`, `categorize`. */
    val type: String,
    /** The full title, with its namespace prefix. */
    val title: String,
    /** The namespace number, since the stream sends the number and not the name. */
    val namespace: Int,
    /** Who made the change, absent where the stream withheld it. */
    val user: String?,
    /** The edit summary or log reason. */
    val comment: String?,
    /** When it happened, as the stream reported it. */
    val timestamp: Instant?,
    /** The revision the change produced, absent on a log event. */
    val revisionId: Long? = null,
    /** The revision it was made from, absent on a page creation. */
    val previousRevisionId: Long? = null,
    /** Whether it was flagged a bot edit. */
    val isBot: Boolean = false,
    /** Whether the editor marked it minor. */
    val isMinor: Boolean = false,
    /**
     * The position in the stream this event was at.
     *
     * Kept so a bot that stops can resume from where it left off instead of from now, which is the difference
     * between missing an hour of edits and not.
     */
    val offset: String? = null,
) {
    /** Whether the event is from [wiki] and in one of [namespaces]. */
    public fun matches(wiki: String, namespaces: Set<Int> = emptySet()): Boolean =
        this.wiki == wiki && (namespaces.isEmpty() || namespace in namespaces)
}

package com.fenakhay.kwikibot.client.model

import kotlin.time.Instant

/** A queue in the new pages feed: how long it is, and how long its oldest entry has waited. */
public data class TriageBacklog(
    /** How many pages are in it. */
    val count: Long,
    /**
     * When the longest-waiting of them entered the queue or last changed review state, or `null` when the
     * queue is empty.
     */
    val oldest: Instant?,
)

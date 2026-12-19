package com.fenakhay.kwikibot.client.model

import kotlin.time.Instant

/** One notification from Echo. */
public data class Notification(
    /** The notification's own id, which is what marking it read names. */
    val id: Long,
    /** `edit-user-talk`, `mention`, `thank-you-edit`, `reverted`. */
    val type: String,
    /** The page it is about, absent for notifications that are about no page. */
    val title: String?,
    /** Who caused it, absent where the wiki did not say. */
    val agent: String?,
    /** When it happened. */
    val timestamp: Instant?,
    /** Whether it has already been seen. */
    val isRead: Boolean,
)

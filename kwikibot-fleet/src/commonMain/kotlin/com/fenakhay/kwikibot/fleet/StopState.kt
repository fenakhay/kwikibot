package com.fenakhay.kwikibot.fleet

import kotlin.time.Instant

/**
 * What a [SharedStop] last found, for a host to show beside its kill switch.
 *
 * Whether the answer is still trusted is not here, since that changes with time rather than with a read: an
 * answer is trusted for [SharedStop]'s `staleAfter` after [readAt].
 *
 * @property allowed whether the page last read said the bots may run, or `null` before any read succeeded.
 * @property readAt when that answer was read, or `null` before any read succeeded.
 * @property lastError why the latest read failed, or `null` when it did not.
 * @property failedAt when the latest read failed, or `null` when it did not.
 */
public data class StopState(
    val allowed: Boolean? = null,
    val readAt: Instant? = null,
    val lastError: Throwable? = null,
    val failedAt: Instant? = null,
)

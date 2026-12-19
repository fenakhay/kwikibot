package com.fenakhay.kwikibot.model.user

import kotlin.time.Instant

/** The block in force on an account. */
public data class BlockInfo(
    /** The block's own id, which is what an unblock names. */
    val id: Long? = null,
    /** Who imposed it. */
    val by: String? = null,
    /** The reason given, which readers of a talk page will see. */
    val reason: String? = null,
    /** When it started. */
    val since: Instant? = null,
    /** When the block ends. `null` means it does not. */
    val expiry: Instant? = null,
    /** Whether the block covers only some pages or actions rather than the whole wiki. */
    val isPartial: Boolean = false,
) {
    /** Whether the block never expires. */
    val isInfinite: Boolean
        get() = expiry == null
}

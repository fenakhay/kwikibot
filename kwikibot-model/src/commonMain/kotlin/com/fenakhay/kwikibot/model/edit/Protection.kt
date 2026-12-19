package com.fenakhay.kwikibot.model.edit

import kotlin.time.Instant

/**
 * One protection entry on a page: an action, the group allowed to perform it, and an expiry.
 *
 * @param action the restricted action, such as `edit` or `move`.
 * @param level the group that may still perform it, such as `sysop` or `autoconfirmed`.
 * @param expiry when the restriction lapses, or [Expiry.Never] if it does not.
 * @param cascading whether the protection propagates to transcluded pages.
 */
public data class Protection(
    val action: String,
    val level: String,
    val expiry: Expiry = Expiry.Never,
    val cascading: Boolean = false,
) {
    /** Whether this protection is still in force at [now]. */
    public fun isActiveAt(now: Instant): Boolean =
        when (expiry) {
            is Expiry.Never -> true
            is Expiry.At -> expiry.instant > now
        }

    /** The protection levels MediaWiki names, which a wiki may extend. */
    public companion object {
        /** The level MediaWiki reports when only administrators may act. */
        public const val SYSOP: String = "sysop"

        /** The level MediaWiki reports for semi-protection. */
        public const val AUTOCONFIRMED: String = "autoconfirmed"
    }
}

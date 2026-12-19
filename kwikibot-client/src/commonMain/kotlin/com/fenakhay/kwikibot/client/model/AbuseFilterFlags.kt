package com.fenakhay.kwikibot.client.model

/** The state of an abuse filter. */
public data class AbuseFilterFlags(
    /** Whether it checks edits at all. */
    val isEnabled: Boolean,
    /** Whether it has been deleted, which leaves it listed but inert. */
    val isDeleted: Boolean,
    /** Whether its rules are hidden from the public. */
    val isPrivate: Boolean,
    /** Whether it reads protected variables, which hides its rules from more people still. */
    val isProtected: Boolean,
    /** Whether it is hidden even from administrators. Always false before MediaWiki 1.47. */
    val isSuppressed: Boolean,
)

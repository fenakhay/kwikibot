package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.service.AbuseFilterProperty
import kotlin.time.Instant

/**
 * One abuse filter, as AbuseFilter describes it.
 *
 * Only what was asked for is filled in. A property the account may not see is left out, and from MediaWiki
 * 1.47 named in [redacted], so a missing pattern is not mistaken for an empty one.
 */
public data class AbuseFilter(
    /** The filter's number. */
    val id: Long,
    /** The public description. */
    val description: String? = null,
    /** What the filter does when it matches: `warn`, `disallow`, `tag`. */
    val actions: List<String> = emptyList(),
    /** The rules it matches against. */
    val pattern: String? = null,
    /** Notes left by its editors. */
    val comments: String? = null,
    /** How often it has matched. */
    val hits: Long? = null,
    /** Who last changed it. */
    val lastEditor: String? = null,
    /** When it was last changed. */
    val lastEdited: Instant? = null,
    /** Its state, when [AbuseFilterProperty.FLAGS] was asked for. */
    val flags: AbuseFilterFlags? = null,
    /** The properties asked for that the wiki withheld from this account. */
    val redacted: Set<AbuseFilterProperty> = emptySet(),
)

package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.service.AbuseLogProperty
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject

/**
 * One action an abuse filter matched, as AbuseFilter's log records it.
 *
 * Only what was asked for is filled in. What the account may not see of an entry is left out: the filter id,
 * the revision and the details of a filter whose details it may not see.
 */
public data class AbuseLogEntry(
    /** The entry's own number. */
    val id: Long,
    /**
     * The filter that matched: `"12"`, or `"global-12"` for a filter the central wiki defines for every wiki.
     */
    val filterId: String? = null,
    /** The public description of that filter. */
    val filter: String? = null,
    /** Who took the action, an account or an IP address. */
    val user: String? = null,
    /** The page the action was on. */
    val page: PageRef? = null,
    /** What was attempted: `edit`, `move`, `upload`, `createaccount`. */
    val action: String? = null,
    /** What the filter did: `warn`, `disallow`, `tag`. Empty when it only logged, or when not asked for. */
    val result: List<String> = emptyList(),
    /** When the action was attempted. */
    val timestamp: Instant? = null,
    /** The revision the action saved, for an action that went through and saved one. */
    val revision: RevisionId? = null,
    /** Every variable the filter saw, by name, when [AbuseLogProperty.DETAILS] was asked for. */
    val details: JsonObject? = null,
    /** Whether the entry has been hidden, when [AbuseLogProperty.HIDDEN] was asked for. */
    val hidden: Boolean? = null,
    /**
     * The wiki the action was on, which only the central wiki of a family reports, since its log has the
     * matches of its global filters on every wiki.
     */
    val wiki: WikiId? = null,
)

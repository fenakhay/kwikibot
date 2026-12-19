package com.fenakhay.kwikibot.client.model

import kotlin.time.Instant

/** The views of one page, or of a whole project, over one hour, day or month. */
public data class PageviewCount(
    /** When the hour, day or month counted starts, in UTC. */
    val timestamp: Instant,
    /** How many times the page was viewed in it. */
    val views: Long,
    /** The project counted, as the API names it: `en.wikipedia`. */
    val project: String,
    /** How the readers reached it. */
    val access: PageviewAccess,
    /** Who the readers were. */
    val agent: PageviewAgent,
    /** How long the count covers. */
    val granularity: PageviewGranularity,
    /** The page, as its full title with spaces, or `null` for a count of a whole project. */
    val title: String? = null,
)

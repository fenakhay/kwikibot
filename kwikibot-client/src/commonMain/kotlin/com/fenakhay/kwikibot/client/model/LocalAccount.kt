package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.user.BlockInfo
import kotlin.time.Instant

/** An account on one wiki, as [GlobalUserInfo] lists them. */
public data class LocalAccount(
    /** The wiki, by database name. */
    val wiki: WikiId,
    /** How many edits it has made there. */
    val editCount: Long = 0,
    /**
     * When it was made there. For an account older than the wiki's records, CentralAuth gives the time it was
     * asked instead.
     */
    val registration: Instant? = null,
    /** The groups it is in there. */
    val groups: List<String> = emptyList(),
    /** The block on it there, or `null` when there is none or the block is suppressed. */
    val block: BlockInfo? = null,
    /** The wiki's address, for an attached account. */
    val url: String? = null,
    /** Its id on that wiki, for an attached account. */
    val id: Long? = null,
    /** When it was attached to the global account, for an attached account. */
    val attached: Instant? = null,
    /**
     * How it came to be attached, such as `login`, `password`, `new` or `primary`, for an attached account.
     */
    val attachMethod: String? = null,
)

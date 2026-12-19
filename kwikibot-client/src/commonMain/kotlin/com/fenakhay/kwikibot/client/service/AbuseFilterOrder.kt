package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/**
 * Which end of the id range [ExtensionService.abuseFilters] starts from.
 *
 * Sent as `newer` and `older`, which MediaWiki 1.47 kept as aliases of its new `ascending` and `descending`
 * and which every older release takes.
 */
@MediaWikiParameter("query+abusefilters", "abfdir")
public enum class AbuseFilterOrder(internal val apiValue: String) {
    /** Filter 1 first: the oldest filters. */
    LOWEST_ID_FIRST("newer"),

    /** The newest filter first. */
    HIGHEST_ID_FIRST("older"),
}

package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** Which way through time a stream of activity runs. */
@MediaWikiParameter("query+logevents", "ledir")
@MediaWikiParameter("query+recentchanges", "rcdir")
@MediaWikiParameter("query+watchlist", "wldir")
@MediaWikiParameter("query+abuselog", "afldir")
public enum class TimeOrder(internal val apiValue: String) {
    /** Newest first, which is what a log page shows. */
    NEWEST_FIRST("older"),

    /** Oldest first, which is what catching up from a saved position needs. */
    OLDEST_FIRST("newer"),
}

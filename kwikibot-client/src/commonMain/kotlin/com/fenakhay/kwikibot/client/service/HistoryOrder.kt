package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** Which end of a page history to start from. */
@MediaWikiParameter("query+revisions", "rvdir")
@MediaWikiParameter("query+allrevisions", "arvdir")
@MediaWikiParameter("query+alldeletedrevisions", "adrdir")
@MediaWikiParameter("query+deletedrevisions", "drvdir")
public enum class HistoryOrder(internal val apiValue: String) {
    /** Newest first, which is what a page history shows. */
    NEWEST_FIRST("older"),

    /** Oldest first, which is what "who created this page" needs. */
    OLDEST_FIRST("newer"),
}

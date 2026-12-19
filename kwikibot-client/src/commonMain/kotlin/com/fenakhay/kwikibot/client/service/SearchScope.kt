package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** Which part of a page a search should look at. */
@MediaWikiParameter("query+search", "srwhat")
public enum class SearchScope(internal val apiValue: String) {
    /** Full-text search, the default a reader gets. */
    TEXT("text"),

    /** Titles only. */
    TITLE("title"),

    /** Titles, treating the query as a prefix — the search box dropdown. */
    NEAR_MATCH("nearmatch"),
}

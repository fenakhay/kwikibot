package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** How search results should be ordered. */
@MediaWikiParameter("query+search", "srsort")
public enum class SearchSort(internal val apiValue: String) {
    /** What the search engine thinks is the best match. */
    RELEVANCE("relevance"),

    /** Most recently edited first. */
    LAST_EDIT_DESCENDING("last_edit_desc"),

    /** Oldest edited first. */
    LAST_EDIT_ASCENDING("last_edit_asc"),

    /** Newest page first. */
    CREATED_DESCENDING("create_timestamp_desc"),

    /** Oldest page first. */
    CREATED_ASCENDING("create_timestamp_asc"),

    /** By title, as a reader would sort them. */
    TITLE("title_natural_asc"),
}

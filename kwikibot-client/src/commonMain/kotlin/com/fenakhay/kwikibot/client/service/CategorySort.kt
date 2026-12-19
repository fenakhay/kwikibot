package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** The order a category's members come back in. */
@MediaWikiParameter("query+categorymembers", "cmsort")
public enum class CategorySort(internal val apiValue: String) {
    /** By the sortkey the page was filed under, which is the order a reader sees. */
    SORTKEY("sortkey"),

    /** By when the page joined the category, newest last. The way to find recent additions. */
    TIMESTAMP("timestamp"),
}

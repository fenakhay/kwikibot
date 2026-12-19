package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** The order [ExtensionService.newPages] reads the feed in. */
@MediaWikiParameter("pagetriagelist", "dir")
public enum class NewPagesOrder(internal val apiValue: String, internal val offsetKey: String?) {
    /** The most recently created first, which is the feed's own default. */
    NEWEST_FIRST("newestfirst", CREATED),

    /** The longest-waiting first, which is where a backlog drive starts. */
    OLDEST_FIRST("oldestfirst", CREATED),

    /**
     * The most recently reviewed first.
     *
     * PageTriage continues a list by creation time whatever its order, so a list in review order cannot be
     * continued: it stops after one batch of at most 200 pages.
     */
    NEWEST_REVIEW_FIRST("newestreview", null),

    /** The least recently reviewed first, stopping after one batch as [NEWEST_REVIEW_FIRST] does. */
    OLDEST_REVIEW_FIRST("oldestreview", null),
}

/** Where in a feed entry the next request resumes from. */
private const val CREATED = "creation_date_utc"

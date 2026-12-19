package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.client.Wiki

/**
 * A [PageSource] that can say how many pages it will give before giving them, so that a run's progress has a
 * total from the start.
 */
public interface CountedPageSource : PageSource {

    /**
     * How many pages [pages] will give on [wiki], or `null` when that cannot be told without listing them.
     */
    public suspend fun count(wiki: Wiki): Int?
}

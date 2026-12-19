package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.page.PageRef
import kotlinx.coroutines.flow.Flow

/** How many pages this source will give on [wiki], when it can tell; see [CountedPageSource]. */
public suspend fun PageSource.count(wiki: Wiki): Int? = (this as? CountedPageSource)?.count(wiki)

/** A source giving [pages], which says it will give [count] of them. */
internal fun counted(count: suspend (Wiki) -> Int?, pages: (Wiki) -> Flow<PageRef>): PageSource =
    object : CountedPageSource {
        override fun pages(wiki: Wiki): Flow<PageRef> = pages(wiki)

        override suspend fun count(wiki: Wiki): Int? = count(wiki)
    }

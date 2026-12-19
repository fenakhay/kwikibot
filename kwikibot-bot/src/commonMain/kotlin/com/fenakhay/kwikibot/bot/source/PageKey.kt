package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace

/**
 * A page as the filters tell pages apart: by wiki and title. A listing names a page with its id and a title
 * names it without, and a link may carry a section; all of them are the same page here.
 */
internal data class PageKey(val wiki: WikiId, val namespace: Namespace, val text: String)

/** This page's [PageKey]. */
internal val PageRef.key: PageKey
    get() = PageKey(wiki, title.namespace, title.text)

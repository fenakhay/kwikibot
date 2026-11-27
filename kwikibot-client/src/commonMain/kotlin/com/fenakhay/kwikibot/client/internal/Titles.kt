package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.model.title.Title

/**
 * This title without its `#fragment`, which names a part of a page and not another page: what a wiki's answer
 * about the page is keyed by.
 */
internal fun Title.Local.withoutFragment(): Title.Local =
    if (fragment == null) this else copy(fragment = null)

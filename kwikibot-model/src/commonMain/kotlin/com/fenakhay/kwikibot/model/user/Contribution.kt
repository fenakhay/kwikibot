package com.fenakhay.kwikibot.model.user

import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.Revision

/** One edit by a user, as the contributions list reports it. */
public data class Contribution(
    /** The page edited. */
    val page: PageRef,
    /** The revision the edit produced, carrying its author, size and summary. */
    val revision: Revision,
    /** Whether this edit created the page. */
    val isNew: Boolean = false,
    /** Whether it is still the page's newest revision. */
    val isTop: Boolean = false,
    /** How many bytes the page gained, negative for a removal. */
    val sizeChange: Int = 0,
)

package com.fenakhay.kwikibot.model.render

import com.fenakhay.kwikibot.model.page.PageRef

/**
 * A link a page resolves to once its templates have expanded.
 *
 * [exists] is the part worth having: `prop=links` on a query does not report it, so finding the red links on
 * a page otherwise costs a second request.
 */
public data class ResolvedLink(
    /** Where the link points. */
    val page: PageRef,
    /** Whether that page exists. False is a red link. */
    val exists: Boolean,
)

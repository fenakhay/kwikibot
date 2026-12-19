package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.page.PageRef

/** One problem the Linter extension found on a page. */
public data class LintError(
    /** The error's own id, stable while the problem is still on the page. */
    val id: Long,
    /** `obsolete-tag`, `missing-end-tag`, `stripped-tag`, `bogus-image-options`. */
    val category: String,
    /** The page it was found on. */
    val page: PageRef?,
    /** Where in the wikitext it is, as a byte offset range. */
    val range: IntRange? = null,
    /** Whatever else Linter recorded about it, which varies by category. */
    val details: Map<String, String> = emptyMap(),
)

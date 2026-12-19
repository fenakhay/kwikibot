package com.fenakhay.kwikibot.model.page

/**
 * How much a category holds.
 *
 * MediaWiki counts these as it goes rather than on demand, so they are cheap to ask for and occasionally a
 * little behind. Close enough to decide whether a category needs splitting; not a substitute for enumerating
 * it when the exact set matters.
 */
public data class CategoryInfo(
    /** Everything in the category: pages, files and subcategories together. */
    val size: Int,
    /** Ordinary pages, excluding files and subcategories. */
    val pages: Int,
    /** Files in the category. */
    val files: Int,
    /** Subcategories. */
    val subcategories: Int,
    /** Whether the category is hidden from the box at the foot of its members. */
    val hidden: Boolean = false,
)

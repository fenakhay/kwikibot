package com.fenakhay.kwikibot.model.page

/**
 * A link to another wiki through the interwiki map.
 *
 * Distinct from a [LanguageLink]: an interwiki link points sideways at a different project, `w:Etsy` rather
 * than at the same subject in another language.
 */
public data class InterwikiLink(
    /** The interwiki prefix, `w` for Wikipedia. */
    val prefix: String,
    /** The title on the other wiki. */
    val title: String,
    /** The full URL, when it was asked for. */
    val url: String? = null,
)

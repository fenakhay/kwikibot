package com.fenakhay.kwikibot.model.render

/**
 * One heading in a page, as MediaWiki renders it.
 *
 * Not the same view as the wikitext parser's own section tree: this is what the wiki produced, so a heading a
 * template generated appears here and not there. Only this view carries [index], and only [index] can be
 * given to an edit, so this is the step before changing one section of a page.
 */
public data class RenderedSection(
    /** What an edit takes as its section. A string: the wiki numbers some subsections `T-1`. */
    val index: String,
    /** The heading text, with markup already resolved. */
    val heading: String,
    /** The heading level, `2` for a second-level heading. */
    val level: Int,
    /** Depth in the contents list, which starts at 1 whatever the heading level is. */
    val tocLevel: Int,
    /** The section number as the contents list shows it, `1.2`. */
    val number: String,
    /** The fragment that links to this section. */
    val anchor: String,
    /** Where the section starts in the wikitext, or `null` for one a template produced. */
    val byteOffset: Int?,
)

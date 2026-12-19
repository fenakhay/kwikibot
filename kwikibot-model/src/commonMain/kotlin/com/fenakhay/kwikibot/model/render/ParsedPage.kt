package com.fenakhay.kwikibot.model.render

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef

/**
 * What a page or a draft turns into once the wiki has parsed it.
 *
 * Only what was asked for is filled in; the rest is empty. Every list is what the wiki resolved *after*
 * templates expanded, which is why asking about unsaved wikitext is useful: it answers what an edit would
 * produce before the edit is made.
 */
public data class ParsedPage(
    /** The rendered HTML, when it was asked for. */
    val html: String? = null,
    /** The headings, each carrying the index an edit takes. */
    val sections: List<RenderedSection> = emptyList(),
    /** Every page the text links to, red links included. */
    val links: List<ResolvedLink> = emptyList(),
    /** Every template it transcludes, after expansion rather than as written. */
    val templates: List<ResolvedLink> = emptyList(),
    /** Categories the page files itself under, in the order the wiki lists them. */
    val categories: List<PageRef> = emptyList(),
    /** Files the page uses. */
    val images: List<PageRef> = emptyList(),
    /** External URLs the page links to. */
    val externalLinks: List<String> = emptyList(),
    /** The revision parsed, absent when unsaved wikitext was. */
    val revision: RevisionId? = null,
    /** How much of each parser limit the parse used, when that was asked for. */
    val limitReport: LimitReport? = null,
)

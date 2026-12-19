package com.fenakhay.kwikibot.protocol.decode

import com.fenakhay.kwikibot.model.page.ContentModel
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.Revision

/** One entry from a `query` result's `pages` collection. */
public sealed interface PageResult {

    /** A page that exists. */
    public data class Existing(
        /** Which page this is. */
        val ref: PageRef,
        /** What kind of content it holds. */
        val contentModel: ContentModel,
        /** Whether it redirects elsewhere. */
        val isRedirect: Boolean,
        /** Its newest revision, absent when the query did not ask for revisions. */
        val latestRevision: Revision?,
        /** Its text, absent when the query asked for no content. */
        val content: PageContent?,
    ) : PageResult

    /** A well-formed title with no page behind it. */
    public data class Missing(
        /** The title that named no page. */
        val ref: PageRef
    ) : PageResult

    /** A title MediaWiki refused, with the reason it gave. */
    public data class Invalid(
        /** The title as it was sent. */
        val raw: String,
        /** Why the wiki refused it. */
        val reason: String,
    ) : PageResult
}

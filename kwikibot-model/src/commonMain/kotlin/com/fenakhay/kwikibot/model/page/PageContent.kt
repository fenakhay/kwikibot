package com.fenakhay.kwikibot.model.page

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.title.Title
import kotlin.time.Instant

/**
 * A page as it was at one revision: an immutable snapshot, not a live handle.
 *
 * Editing takes [revisionId] back as the base revision, which is what lets the wiki detect an edit conflict
 * rather than silently overwriting a concurrent edit.
 */
public data class PageContent(
    /** Which page this is, and on which wiki. */
    val ref: PageRef,
    /**
     * The revision this text was read at.
     *
     * Pass it back as an edit's base revision: it is what lets the wiki refuse an edit computed from text
     * somebody has since changed.
     */
    val revisionId: RevisionId,
    /** The wikitext, byte for byte as the wiki stored it. */
    val text: String,
    /** What kind of content [text] is. Only wikitext can be given to the wikitext parser. */
    val contentModel: ContentModel = ContentModel.WIKITEXT,
    /** When the revision was made, absent when the query did not ask for it. */
    val timestamp: Instant? = null,
    /**
     * Where this page redirects, or `null` if it is not a redirect.
     *
     * A [Title] rather than a [Title.Local]: a redirect may point at another wiki.
     */
    val redirectTarget: Title? = null,
    /**
     * Who made the revision, absent when the query did not ask or revision deletion has hidden the author.
     */
    @IntroducedAt("1.6.0") val user: String? = null,
) {
    /** Whether this page is a redirect. */
    val isRedirect: Boolean
        get() = redirectTarget != null

    /** The page title, for convenience. */
    val title: Title.Local
        get() = ref.title
}

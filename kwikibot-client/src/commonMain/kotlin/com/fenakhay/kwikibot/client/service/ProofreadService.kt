package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.model.page.PageRef

/**
 * Wikisource's scanned pages.
 *
 * Needs the ProofreadPage extension, which only Wikisource and its sisters have; every method refuses without
 * it rather than returning nothing.
 */
public interface ProofreadService {

    /** The proofreading quality of pages, keyed by the ref asked for. */
    public suspend fun quality(refs: Collection<PageRef>): Map<PageRef, ProofreadQuality>

    /** The index a scanned page belongs to, which is the book it is part of. */
    public suspend fun indexOf(ref: PageRef): PageRef?

    /**
     * The scanned pages of an index, in page order.
     *
     * Read from what the index transcludes, which is how the extension itself decides.
     */
    public suspend fun pagesOf(index: PageRef): List<PageRef>
}

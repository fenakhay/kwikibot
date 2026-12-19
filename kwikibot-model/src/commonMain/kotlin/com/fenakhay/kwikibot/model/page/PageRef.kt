package com.fenakhay.kwikibot.model.page

import com.fenakhay.kwikibot.model.PageId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title

/**
 * A page, named but not loaded.
 *
 * A pure value: constructing one performs no I/O and says nothing about whether the page exists. Content is
 * fetched explicitly, which is what keeps request counts visible.
 *
 * Two references are equal only when every property is: a reference a listing returns carries [pageId] and
 * one built from a title does not, and a title's section counts too, so the two are not equal though they
 * name the same page. Compare [wiki] and [title] without its section where that matters, as `distinctPages`
 * and `excluding` do.
 */
public data class PageRef(
    /** The wiki the page is on. Comparing references from two wikis is what this prevents. */
    val wiki: WikiId,
    /** The title, already parsed into a namespace and the text after it. */
    val title: Title.Local,
    /**
     * The wiki's own id for the page, when it is known.
     *
     * Absent for a reference built from a title alone, and stable across moves where a title is not, so it is
     * the safer thing to record in a log.
     */
    val pageId: PageId? = null,
) {
    /** The namespace the page lives in. */
    val namespace: Namespace
        get() = title.namespace

    /** The title and the wiki it is on, `volcano@enwiktionary`. */
    override fun toString(): String = "$title@$wiki"
}

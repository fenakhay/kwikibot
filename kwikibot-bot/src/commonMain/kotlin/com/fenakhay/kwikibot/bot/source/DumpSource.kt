package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.XmlDump
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.ContentModel
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Title
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.io.files.Path

/**
 * A [PageSource] whose pages come with their text, as the pages of a dump do.
 *
 * A dry run given one through `BotRunBuilder.source(pages, wiki)` works on that text rather than reading the
 * wiki.
 */
public interface ContentPageSource : PageSource {

    /** The pages this source names on [wiki], each with its text, as a cold flow. */
    public fun contents(wiki: Wiki): Flow<PageContent>
}

/** The pages of the XML dump at [path] in [namespaces], or in every namespace when it is empty. */
internal class DumpPageSource(private val path: Path, private val namespaces: Set<Int>) : ContentPageSource {

    override fun pages(wiki: Wiki): Flow<PageRef> = XmlDump.flow(path, namespaces).map { wiki.ref(it.title) }

    override fun contents(wiki: Wiki): Flow<PageContent> = XmlDump.flow(path, namespaces).map { it.on(wiki) }
}

/** This page as [wiki] would give it, at the revision the dump holds. */
private fun DumpPage.on(wiki: Wiki): PageContent =
    PageContent(
        ref = wiki.ref(title),
        revisionId = RevisionId(revisionId),
        text = text,
        contentModel = model?.let { ContentModel(it) } ?: ContentModel.WIKITEXT,
        timestamp = timestamp,
        redirectTarget = redirectTarget?.let { wiki.parse(it) }?.takeUnless { it is Title.Invalid },
        user = contributor,
    )

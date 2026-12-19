package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.model.dump.CachedDump
import com.fenakhay.kwikibot.model.page.PageRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.io.files.Path

/**
 * Where a bot run gets its pages.
 *
 * A function of a wiki rather than a ready-made [Flow], so a source can be named on a command line before a
 * session exists to run it against.
 */
public fun interface PageSource {

    /** The pages this source names, as a cold flow. */
    public fun pages(wiki: Wiki): Flow<PageRef>

    /** The sources a bot most often reads its work from. */
    public companion object {

        /** A source that yields the given pages, resolved against the wiki when it runs. */
        public fun titles(titles: List<String>): PageSource =
            counted({ titles.size }) { wiki -> titles.asFlow().map { wiki.ref(it) } }

        /** Every source in turn, in the order given. Counted when every one of [sources] is. */
        public fun concat(sources: List<PageSource>): PageSource =
            counted({ wiki -> sources.map { it.count(wiki) ?: return@counted null }.sum() }) { wiki ->
                flow { sources.forEach { source -> emitAll(source.pages(wiki)) } }
            }

        /** A source that yields nothing, for the case where nothing was asked for. */
        public val EMPTY: PageSource = PageSource { emptyList<PageRef>().asFlow() }

        /**
         * The pages of the XML dump at [path], in the dump's order, with the text it holds for each, so that
         * a bot can be run over a whole dump to see what it would do without reading the wiki; see
         * [ContentPageSource]. The dump is read as `XmlDump.flow` reads it, on every processor.
         *
         * A directory is read as the release it holds, laid out as Wikimedia's dump server keeps one, as
         * `DumpCache.open` reads it, file after file in the order its pages come in.
         *
         * @param path the dump: plain XML, `.gz` or `.bz2`, or a release's directory.
         * @param namespaces the namespaces whose pages are wanted, or every one when it is empty.
         * @throws IllegalArgumentException for a directory that holds no release.
         */
        public fun dump(path: Path, namespaces: Set<Int> = emptySet()): ContentPageSource =
            dumpPageSource(path, namespaces)

        /**
         * The pages of [dump], a release kept by a `DumpCache`, file after file in the order its pages come
         * in, with the text it holds for each; see [ContentPageSource]. A run that records its state names it
         * by the release, so the next release starts the state afresh.
         *
         * @param dump the release to read.
         * @param namespaces the namespaces whose pages are wanted, or every one when it is empty.
         */
        public fun dump(dump: CachedDump, namespaces: Set<Int> = emptySet()): ContentPageSource =
            cachedDumpSource(dump, namespaces)
    }
}

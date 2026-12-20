package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.XmlDump
import com.fenakhay.kwikibot.client.model.dump.CachedDump
import com.fenakhay.kwikibot.client.model.dump.DumpCache
import com.fenakhay.kwikibot.client.model.dump.DumpSet
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.ContentModel
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Title
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * A [PageSource] whose pages come with their text, as the pages of a dump do.
 *
 * A run given one through `BotRunBuilder.source(pages, wiki)` decides from that text: a dry run reads nothing
 * from the wiki, and a run that saves reads only the pages the text says it would change.
 */
public interface ContentPageSource : PageSource {

    /** The pages this source names on [wiki], each with its text, as a cold flow. */
    public fun contents(wiki: Wiki): Flow<PageContent>

    /**
     * Which release of its pages this source reads on [wiki], such as `enwiktionary-current-2026-11-01`, or
     * `null` when it cannot say. A run that records its state and was given no version of its own uses this
     * one, so a new release starts the state afresh.
     */
    public fun version(wiki: Wiki): String? = null
}

/** The pages [read] gives, as one release, [release], when it names one. */
internal class DumpPageSource(
    private val read: (Wiki) -> Flow<DumpPage>,
    private val release: (Wiki) -> String? = { null },
) : ContentPageSource {

    override fun pages(wiki: Wiki): Flow<PageRef> = read(wiki).map { wiki.ref(it.title) }

    override fun contents(wiki: Wiki): Flow<PageContent> = read(wiki).map { it.on(wiki) }

    override fun version(wiki: Wiki): String? = release(wiki)
}

/**
 * A source of the XML dump at [path], or of the release in the directory at [path], in [namespaces], or in
 * every namespace when it is empty.
 */
internal fun dumpPageSource(path: Path, namespaces: Set<Int>): ContentPageSource {
    if (SystemFileSystem.metadataOrNull(path)?.isDirectory != true) {
        return DumpPageSource({ XmlDump.flow(path, namespaces) })
    }
    val release =
        requireNotNull(DumpCache.open(path)) {
            "$path holds no release laid out as Wikimedia's dump server keeps one: " +
                "other/<dataset>/<wiki>/<date>/xml/bzip2 or <wiki>/<date>"
        }
    return cachedDumpSource(release, namespaces)
}

/** A source of [dump]'s pages in [namespaces], named by its release. */
internal fun cachedDumpSource(dump: CachedDump, namespaces: Set<Int>): ContentPageSource =
    DumpPageSource({ dump.flow(namespaces) }, { versionOf(dump) })

/**
 * The newest complete dump of [set] of [wiki] on disk, or the one made on [date], found in the cache when the
 * source is read. [wiki] is the run's own wiki when it is `null`. Nothing is downloaded: a source has no user
 * agent to ask with, and a mistyped one should not start a download of gigabytes.
 */
internal class WikiDumpSource(
    private val wiki: String?,
    private val set: DumpSet,
    private val date: LocalDate?,
    private val namespaces: Set<Int>,
) : ContentPageSource {

    override fun pages(wiki: Wiki): Flow<PageRef> = flow {
        emitAll(find(wiki).flow(namespaces).map { wiki.ref(it.title) })
    }

    override fun contents(wiki: Wiki): Flow<PageContent> = flow {
        emitAll(find(wiki).flow(namespaces).map { it.on(wiki) })
    }

    override fun version(wiki: Wiki): String? = runCatching { versionOf(find(wiki)) }.getOrNull()

    private fun find(on: Wiki): CachedDump {
        val name = wiki ?: on.id.dbName
        val cache =
            checkNotNull(dumpCaches()) { "no directory to keep dumps in: set ${DumpCache.CACHE_VARIABLE}" }
        val choice = if (set == DumpSet.Export.CURRENT) "" else " --set ${set.id}"
        val day = date?.let { " --date $it" }.orEmpty()
        return checkNotNull(cache.find(name, set, date)) {
            "there is no ${set.id} dump of $name on disk; run `kwikibot dump get $name$choice$day` first"
        }
    }
}

/** Where `wikidump:` looks for dumps, which a test replaces. */
internal var dumpCaches: () -> DumpCache? = { DumpCache.default() }

/** The release [dump] is, as a run's state names it. */
private fun versionOf(dump: CachedDump): String = "${dump.wiki}-${dump.set.id}-${dump.date}"

/** This page as [wiki] would give it, at the revision the dump holds. */
private fun DumpPage.on(wiki: Wiki): PageContent =
    PageContent(
        ref = wiki.ref(title),
        revisionId = RevisionId(revisionId),
        text = text,
        contentModel =
            when (val named = model) {
                null -> ContentModel.WIKITEXT
                else -> ContentModel(named)
            },
        timestamp = timestamp,
        redirectTarget =
            redirectTarget?.let { target -> wiki.parse(target).takeUnless { it is Title.Invalid } },
        user = contributor,
    )

package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.DumpSiteInfo
import com.fenakhay.kwikibot.client.model.XmlDump
import com.fenakhay.kwikibot.client.model.availableWorkers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path

/**
 * A release of a dump on disk, in a [DumpCache] or in a directory it reads, such as Toolforge's
 * `/public/dumps`: which files it is made of, which of them are there, and reading its pages in order.
 *
 * A release whose files are not all there reads as nothing: [flow], [scan], [lookup] and [siteInfo] refuse
 * it, since a bot that takes part of a wiki for the whole would conclude that every page missing from it was
 * gone.
 *
 * @property wiki the wiki's database name.
 * @property set which dump it is.
 * @property date the day it is as of.
 * @property directory where its files are.
 * @property isReadOnly whether it is in a directory the cache only reads, which it neither checks nor removes
 *   files from.
 * @param expected every file of the release, with what it must hash to.
 */
public class CachedDump
internal constructor(
    public val wiki: String,
    public val set: DumpSet,
    public val date: LocalDate,
    public val directory: Path,
    public val isReadOnly: Boolean,
    internal val expected: List<DumpFile>,
) {
    /** The files of pages, in the order their pages come in, whether they are there yet or not. */
    public val files: List<Path>
        get() = expected.filterNot { it.isIndex }.map { Path(directory, it.name) }

    /**
     * A [multistream][DumpSet.Legacy.MULTISTREAM] dump's index, which finds a page without reading the rest.
     */
    public val index: Path?
        get() = expected.firstOrNull { it.isIndex }?.let { Path(directory, it.name) }

    /** The files of the release that are not there, or not at the size the release gives. */
    public val missing: List<String>
        get() =
            expected
                .filter { file ->
                    val size = sizeOf(Path(directory, file.name))
                    size == null || (file.size != null && size != file.size)
                }
                .map { it.name }

    /** Whether every file of the release is there. */
    public val isComplete: Boolean
        get() = missing.isEmpty()

    /** How many bytes of the release are on disk. */
    public val size: Long
        get() = expected.sumOf { sizeOf(Path(directory, it.name)) ?: 0L }

    /**
     * The pages of the release, file after file in the order their pages come in, as [XmlDump.flow] reads
     * each.
     *
     * A page so large that its history is split over several files, as a content export of a busy wiki splits
     * it, comes once: from its last file for [DumpRevisions.LATEST], its first for [DumpRevisions.FIRST], and
     * from each for [DumpRevisions.ALL].
     *
     * @throws IllegalStateException when files of the release are missing.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    public fun flow(
        namespaces: Set<Int> = emptySet(),
        workers: Int = availableWorkers(),
        revisions: DumpRevisions = DumpRevisions.LATEST,
    ): Flow<DumpPage> {
        requireComplete()
        return readingOrder(revisions).asFlow().flatMapConcat {
            XmlDump.flow(it, namespaces, workers, revisions)
        }
    }

    /**
     * Passes every page of the release to [block], as [XmlDump.scan] does for each file, in the order [flow]
     * gives them.
     *
     * @throws IllegalStateException when files of the release are missing.
     */
    public suspend fun scan(
        namespaces: Set<Int> = emptySet(),
        workers: Int = availableWorkers(),
        revisions: DumpRevisions = DumpRevisions.LATEST,
        block: suspend (DumpPage) -> Unit,
    ) {
        requireComplete()
        for (path in readingOrder(revisions)) XmlDump.scan(path, namespaces, workers, revisions, block)
    }

    /**
     * The pages with these [titles] or [pageIds], found through a multistream dump's index without reading
     * the rest of the dump.
     *
     * @throws UnsupportedOperationException for a dump that is not a
     *   [multistream][DumpSet.Legacy.MULTISTREAM] one in a single file.
     * @throws IllegalStateException when files of the release are missing.
     */
    public fun lookup(
        titles: Collection<String> = emptyList(),
        pageIds: Collection<Long> = emptyList(),
    ): Flow<DumpPage> {
        val index = index
        val dump = files.singleOrNull()
        if (set != DumpSet.Legacy.MULTISTREAM || index == null || dump == null) {
            throw UnsupportedOperationException(
                "only a multistream dump in one file can be looked up by title"
            )
        }
        requireComplete()
        return XmlDump.flow(dump, index, titles, pageIds)
    }

    /** What the release says about its wiki, from its first file. */
    public fun siteInfo(): DumpSiteInfo? {
        requireComplete()
        return files.firstOrNull()?.let(XmlDump::siteInfo)
    }

    override fun toString(): String = "CachedDump(${set.id} of $wiki on $date at $directory)"

    private fun requireComplete() {
        val missing = missing
        check(missing.isEmpty()) { "$this is missing ${missing.joinToString()}" }
    }

    /**
     * The files to read for [revisions]: every file, except that of a page split over several only the last
     * is read for its latest revision and only the first for its first.
     */
    private fun readingOrder(revisions: DumpRevisions): List<Path> {
        val pages = expected.filterNot { it.isIndex }
        val groups = mutableListOf<MutableList<DumpFile>>()
        for (file in pages) {
            val page = splitPageOf(file.name)
            val last = groups.lastOrNull()
            if (page != null && last != null && splitPageOf(last.first().name) == page) last += file
            else groups += mutableListOf(file)
        }
        return groups
            .flatMap { group ->
                when {
                    group.size == 1 || revisions == DumpRevisions.ALL -> group
                    revisions == DumpRevisions.FIRST -> listOf(group.first())
                    else -> listOf(group.last())
                }
            }
            .map { Path(directory, it.name) }
    }

    private companion object {
        val SPLIT = Regex("""p(\d+)r\d+r\d+""")

        /** The page a file holds part of the history of, when it holds part of one page's history. */
        fun splitPageOf(name: String): Long? =
            SPLIT.findAll(name).lastOrNull()?.let { it.groupValues[1].toLongOrNull() }
    }
}

package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.model.dump.compressionOf
import com.fenakhay.kwikibot.client.model.dump.dumpFlow
import com.fenakhay.kwikibot.client.model.dump.multistreamFlow
import com.fenakhay.kwikibot.client.model.dump.multistreamPages
import com.fenakhay.kwikibot.client.model.dump.readSiteInfo
import com.fenakhay.kwikibot.client.model.dump.scanDump
import com.fenakhay.kwikibot.client.model.dump.sequentialPages
import kotlinx.coroutines.flow.Flow
import kotlinx.io.Source
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** Reads a MediaWiki XML dump without holding it in memory. */
public actual object XmlDump {

    /** See the common declaration. */
    public actual fun pages(path: Path, namespaces: Set<Int>, revisions: DumpRevisions): Sequence<DumpPage> =
        sequence {
            yieldAll(
                sequentialPages(SystemFileSystem.source(path), compressionOf(path), namespaces, revisions)
            )
        }

    /** See the common declaration. */
    public actual fun pages(
        source: Source,
        namespaces: Set<Int>,
        compression: Compression,
        revisions: DumpRevisions,
    ): Sequence<DumpPage> = sequentialPages(source, compression, namespaces, revisions)

    /** See the common declaration. */
    public actual suspend fun scan(
        path: Path,
        namespaces: Set<Int>,
        workers: Int,
        revisions: DumpRevisions,
        block: suspend (DumpPage) -> Unit,
    ) {
        require(workers > 0) { "a scan needs at least one worker" }
        scanDump(path, workers, namespaces, revisions, block)
    }

    /** See the common declaration. */
    public actual fun flow(
        path: Path,
        namespaces: Set<Int>,
        workers: Int,
        revisions: DumpRevisions,
    ): Flow<DumpPage> {
        require(workers > 0) { "a flow needs at least one worker" }
        return dumpFlow(path, workers, namespaces, revisions)
    }

    /** See the common declaration. */
    public actual fun siteInfo(path: Path): DumpSiteInfo? =
        readSiteInfo(SystemFileSystem.source(path), compressionOf(path))

    /** See the common declaration. */
    public actual fun siteInfo(source: Source, compression: Compression): DumpSiteInfo? =
        readSiteInfo(source, compression)

    /** See the common declaration. */
    public actual fun pages(
        dump: Path,
        index: Path,
        titles: Collection<String>,
        pageIds: Collection<Long>,
    ): Sequence<DumpPage> = multistreamPages(dump, index, titles, pageIds)

    /** See the common declaration. */
    public actual fun flow(
        dump: Path,
        index: Path,
        titles: Collection<String>,
        pageIds: Collection<Long>,
        workers: Int,
    ): Flow<DumpPage> {
        require(workers > 0) { "a flow needs at least one worker" }
        return multistreamFlow(dump, index, titles, pageIds, workers)
    }
}

/** How many threads there are to work on. */
@OptIn(kotlin.experimental.ExperimentalNativeApi::class)
public actual fun availableWorkers(): Int = Platform.getAvailableProcessors()

package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.model.dump.blobFlow
import com.fenakhay.kwikibot.client.model.dump.blobLookup
import com.fenakhay.kwikibot.client.model.dump.blobSiteInfo
import com.fenakhay.kwikibot.client.model.dump.compressionOf
import com.fenakhay.kwikibot.client.model.dump.dumpFlow
import com.fenakhay.kwikibot.client.model.dump.multistreamFlow
import com.fenakhay.kwikibot.client.model.dump.multistreamPages
import com.fenakhay.kwikibot.client.model.dump.openDumpFile
import com.fenakhay.kwikibot.client.model.dump.readSiteInfo
import com.fenakhay.kwikibot.client.model.dump.scanDump
import com.fenakhay.kwikibot.client.model.dump.sequentialPages
import kotlinx.coroutines.flow.Flow
import kotlinx.io.Source
import kotlinx.io.files.Path
import org.w3c.dom.Worker
import org.w3c.files.Blob

/** Reads a MediaWiki XML dump without holding it in memory. */
public actual object XmlDump {

    /** See the common declaration. */
    public actual fun pages(path: Path, namespaces: Set<Int>, revisions: DumpRevisions): Sequence<DumpPage> =
        sequence {
            yieldAll(sequentialPages(openDumpFile(path), compressionOf(path), namespaces, revisions))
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
        readSiteInfo(openDumpFile(path), compressionOf(path))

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

    /**
     * The pages of the dump in [blob], in the dump's order, read a slice at a time so that a dump of any size
     * can be read where files are Blobs, as in a browser.
     *
     * bzip2 is decoded on the Web Workers [createWorker] starts, [workers] of them, each running
     * `kwikibot/worker.mjs`; without it, on this thread a block at a time, which keeps yielding it. gzip,
     * which cannot be split, is decoded on one such worker, or on this thread without [createWorker].
     *
     * @param blob the dump, such as a `File` from a file input.
     * @param compression how it is compressed.
     * @param namespaces the namespaces wanted, or every one when it is empty.
     * @param revisions which revisions of each page to read.
     * @param workers how many Web Workers to start for bzip2.
     * @param createWorker what starts one.
     */
    public fun flow(
        blob: Blob,
        compression: Compression,
        namespaces: Set<Int> = emptySet(),
        revisions: DumpRevisions = DumpRevisions.LATEST,
        workers: Int = availableWorkers(),
        createWorker: (() -> Worker)? = null,
    ): Flow<DumpPage> {
        require(workers > 0) { "a flow needs at least one worker" }
        return blobFlow(blob, compression, namespaces, revisions, workers, createWorker)
    }

    /**
     * What the dump in [blob] says about its wiki, or `null` if it says nothing before its first page. Reads
     * as little of the start of [blob] as that takes.
     */
    public suspend fun siteInfo(blob: Blob, compression: Compression): DumpSiteInfo? =
        blobSiteInfo(blob, compression)

    /**
     * The pages of the multistream dump in [dump] whose title is in [titles] or whose id is in [pageIds],
     * found through its index in [index], as the lookup on files finds them. The index is decoded on the Web
     * Workers [createWorker] starts, if it is bzip2 and that is given.
     *
     * @param dump the multistream dump.
     * @param index its index.
     * @param indexCompression how the index is compressed: bzip2 as Wikimedia publishes it, or none.
     * @param titles the titles of the pages wanted.
     * @param pageIds the ids of the pages wanted.
     * @param workers how many Web Workers to start for the index.
     * @param createWorker what starts one.
     */
    public fun flow(
        dump: Blob,
        index: Blob,
        indexCompression: Compression = Compression.BZIP2,
        titles: Collection<String> = emptyList(),
        pageIds: Collection<Long> = emptyList(),
        workers: Int = availableWorkers(),
        createWorker: (() -> Worker)? = null,
    ): Flow<DumpPage> {
        require(workers > 0) { "a flow needs at least one worker" }
        return blobLookup(dump, index, indexCompression, titles, pageIds, workers, createWorker)
    }
}

/** How many threads there are to work on. */
public actual fun availableWorkers(): Int {
    val process: dynamic = js("typeof process === 'undefined' ? null : process")
    if (process == null || process.getBuiltinModule == undefined) {
        val cores: dynamic =
            js("typeof navigator === 'undefined' ? undefined : navigator.hardwareConcurrency")
        return (cores as? Int)?.coerceAtLeast(1) ?: 1
    }
    val os = process.getBuiltinModule("os")
    return (os.availableParallelism() as Int).coerceAtLeast(1)
}

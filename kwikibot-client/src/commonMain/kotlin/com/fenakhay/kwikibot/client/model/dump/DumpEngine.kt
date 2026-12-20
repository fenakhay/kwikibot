@file:Suppress("MagicNumber", "TooManyFunctions", "CyclomaticComplexMethod")

package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.internal.ioDispatcher
import com.fenakhay.kwikibot.client.model.Compression
import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.availableWorkers
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.io.Buffer
import kotlinx.io.RawSource
import kotlinx.io.files.Path

internal const val PIECE = 1 shl 20
internal const val QUEUED_PER_WORKER = 4
private const val BLOCKS_AHEAD_PER_THREAD = 2

internal fun compressionOf(path: Path): Compression {
    val name = path.name.lowercase()
    return when {
        name.endsWith(".bz2") -> Compression.BZIP2
        name.endsWith(".gz") -> Compression.GZIP
        else -> Compression.NONE
    }
}

internal fun decompressing(source: RawSource, compression: Compression): RawSource =
    when (compression) {
        Compression.NONE -> source
        Compression.GZIP -> gunzipping(source)
        Compression.BZIP2 -> Bzip2Source(source)
    }

/** gzip through whatever is fastest here: the JDK's own zlib on the JVM, and [GzipSource] elsewhere. */
internal expect fun gunzipping(source: RawSource): RawSource

/**
 * Reads from a source up to a whole array at a time, taking as many reads as that needs.
 *
 * A failure part way through an array waits for the next read, so that what came before it is still handed
 * on.
 */
internal class PieceReader(private val source: RawSource) {
    private val holding = Buffer()
    private var failure: DumpFormatException? = null

    /** Says how many bytes came into [into], which is none only at the end of the source. */
    fun read(into: ByteArray): Int = read(into, 0, into.size)

    /**
     * Says how many bytes came into [into] from [offset], up to [length], none only at the end of the source.
     */
    fun read(into: ByteArray, offset: Int, length: Int): Int {
        failure?.let { throw it }
        var filled = 0
        try {
            while (filled < length) {
                if (holding.exhausted() && source.readAtMostTo(holding, (length - filled).toLong()) < 0) break
                filled += holding.readAtMostTo(into, offset + filled, offset + length)
            }
        } catch (e: DumpFormatException) {
            if (filled == 0) throw e
            failure = e
        }
        return filled
    }
}

/** Where a dump's bytes come from, read straight into the array they are wanted in. */
internal interface ByteInput : AutoCloseable {
    /**
     * Reads into [into] from [offset], filling [length] bytes unless the input ends first, and says how many
     * came, which is none only at its end.
     */
    fun read(into: ByteArray, offset: Int, length: Int): Int
}

/** A [RawSource]'s bytes, which pass through a buffer on their way, closed with it. */
internal class SourceBytes(private val source: RawSource) : ByteInput {
    private val reader = PieceReader(source)

    override fun read(into: ByteArray, offset: Int, length: Int): Int = reader.read(into, offset, length)

    override fun close() = source.close()
}

/** The file at [path], read without holding it in memory, as directly as the platform allows. */
internal expect fun openDumpBytes(path: Path): ByteInput

/** The decompressed bytes of the dump at [path], compressed as [compression] says. */
internal fun dumpBytes(path: Path, compression: Compression): ByteInput =
    when (compression) {
        Compression.NONE -> openDumpBytes(path)
        Compression.GZIP -> gunzippedBytes(openDumpFile(path))
        Compression.BZIP2 -> SourceBytes(Bzip2Source(openDumpFile(path)))
    }

/** The bytes of gzip data in [source], decompressed as [gunzipping] does, and closing [source] with them. */
internal expect fun gunzippedBytes(source: RawSource): ByteInput

/** Where a dump's bytes come from, a piece at a time. */
internal interface DumpInput : AutoCloseable {
    /**
     * Says how many bytes came into [into], which fills it unless the input has ended, and is none at its
     * end.
     */
    suspend fun read(into: ByteArray): Int
}

/** A dump's bytes from a [RawSource], which is closed with it. */
internal class SourceInput(private val source: RawSource) : DumpInput {
    private val reader = PieceReader(source)

    override suspend fun read(into: ByteArray): Int = reader.read(into)

    override fun close() = source.close()
}

/** Hands each piece of a dump's decompressed XML, in order, to the function it is given. */
internal typealias Pieces = suspend (piece: suspend (ByteArray, Int) -> Unit) -> Unit

/** The pages of [source], on the calling thread and in the order of the dump. Closes it when they end. */
internal fun sequentialPages(
    source: RawSource,
    compression: Compression,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Sequence<DumpPage> =
    sequentialPages({ SourceBytes(decompressing(source, compression)) }, namespaces, revisions)

/** The pages of the dump file at [path], on the calling thread and in the order of the dump. */
internal fun sequentialPages(path: Path, namespaces: Set<Int>, revisions: DumpRevisions): Sequence<DumpPage> =
    sequentialPages({ dumpBytes(path, compressionOf(path)) }, namespaces, revisions)

/**
 * The pages of the bytes [open] gives, on the calling thread and in the order of the dump, each parsed where
 * the splitter keeps it, since nothing else reads it before the next is cut out. Closes them when they end.
 */
private fun sequentialPages(
    open: () -> ByteInput,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Sequence<DumpPage> = sequence {
    open().use { input ->
        val splitter = PageSplitter(revisions = revisions, namespaces = namespaces)
        var more = true
        while (more) {
            more =
                splitter.read(input) { bytes, from, to ->
                    parsePage(bytes, from, to, namespaces)?.let { yield(it) }
                }
        }
        splitter.finish()
    }
}

/** The file at [path], read without holding it in memory. */
internal expect fun openDumpFile(path: Path): RawSource

/** How many threads are worth decoding on for [workers] workers: no more than there are processors. */
internal fun decodersFor(workers: Int): Int = minOf(workers, availableWorkers())

/**
 * Passes the pieces of decompressed XML in [path] to [piece], in order.
 *
 * bzip2 is decoded by [decodersFor] threads, a block each, with [BlockChain] putting the results back in
 * order: on those [platformDecoders] gives, or on coroutines when it gives none. gzip has no boundaries to
 * split on, so it takes one thread however many are offered.
 */
internal suspend fun decompressedPieces(
    path: Path,
    compression: Compression,
    workers: Int,
    piece: suspend (ByteArray, Int) -> Unit,
    platformDecoders: (Int) -> BlockDecoders? = ::platformBlockDecoders,
) {
    val decoders = decodersFor(workers)
    if (compression == Compression.BZIP2 && decoders > 1) {
        val threads = platformDecoders(decoders) ?: PooledBlockDecoders(decoders)
        parallelBzip2({ SourceInput(openDumpFile(path)) }, threads, decoders, piece)
        return
    }

    decompressing(openDumpFile(path), compression).use { input ->
        val bytes = ByteArray(PIECE)
        val reader = PieceReader(input)
        while (true) {
            val count = reader.read(bytes)
            if (count == 0) break
            piece(bytes, count)
            yield()
        }
    }
}

/** UTF-8 through whatever is fastest here, which on JavaScript is the runtime's own decoder. */
internal expect fun decodeUtf8(bytes: ByteArray, start: Int, end: Int): String

/**
 * Decodes bzip2 blocks somewhere other than the calling thread, a block at a time and some number at once.
 */
internal interface BlockDecoders {
    /** The block the range starts with, or `null` if it does not hold a whole valid one. */
    suspend fun decode(bytes: ByteArray, start: Long, end: Long): DecodedRange?

    /**
     * The block the range starts with, as [decode] gives it, decoded into an array from [buffers] where the
     * decoder can write into one, and into one of its own where it cannot.
     */
    suspend fun decode(bytes: ByteArray, start: Long, end: Long, buffers: BlockBuffers): DecodedRange? =
        decode(bytes, start, end)

    fun close()
}

/** The platform's way of decoding blocks on other threads, or `null` to use coroutines on this one's pool. */
internal expect fun platformBlockDecoders(workers: Int): BlockDecoders?

/** Decodes blocks on coroutines of [Dispatchers.Default], [workers] at once. */
internal class PooledBlockDecoders(workers: Int) : BlockDecoders {
    private val decoders = Channel<Bzip2BlockDecoder>(workers)

    init {
        repeat(workers) {
            val _ = decoders.trySend(Bzip2BlockDecoder())
        }
    }

    override suspend fun decode(bytes: ByteArray, start: Long, end: Long): DecodedRange? = withDecoder {
        it.decodeRange(bytes, start, end, MAX_AHEAD_OUTPUT)
    }

    override suspend fun decode(
        bytes: ByteArray,
        start: Long,
        end: Long,
        buffers: BlockBuffers,
    ): DecodedRange? = withDecoder { decoder ->
        val into = buffers.take()
        decoder.decodeRangeInto(bytes, start, end, MAX_AHEAD_OUTPUT, into).also {
            if (it == null) buffers.giveBack(into)
        }
    }

    private suspend fun withDecoder(work: (Bzip2BlockDecoder) -> DecodedRange?): DecodedRange? {
        val decoder = decoders.receive()
        return try {
            withContext(Dispatchers.Default) { work(decoder) }
        } finally {
            val _ = decoders.trySend(decoder)
        }
    }

    override fun close() = Unit
}

/**
 * The arrays blocks decoded ahead are written into, so that a long dump allocates a few rather than one a
 * block. Each block's array comes back as soon as its pages are cut out of it, and at most [count] are kept
 * for the next blocks; one that does not come back, from a block passed over, is simply left to the
 * collector. How many blocks are decoded ahead is bounded by [parallelBzip2], not here, so nothing waits on
 * an array. Arrays from decoders that never take one, as on worker threads that send back their own, are not
 * kept.
 */
internal class BlockBuffers(private val count: Int) {
    private val free = Channel<ByteArray>(count)

    @Volatile private var used = false

    /** An array for the next block. */
    fun take(): ByteArray {
        used = true
        return free.tryReceive().getOrNull() ?: ByteArray(BLOCK_OUTPUT)
    }

    /** Takes back an array whose bytes have been handed on. */
    fun giveBack(bytes: ByteArray) {
        if (used && bytes.size >= BLOCK_OUTPUT) {
            val _ = free.trySend(bytes)
        }
    }
}

/**
 * Passes the pieces of the bzip2 data [input] opens to [piece], in order, with its blocks decoded by
 * [decoders], which are closed at the end, and [threads] of them held ahead. [BlockChain] puts the blocks
 * back in order and checks them as one thread would.
 *
 * At most twice [threads] blocks are decoded or waiting to be read, each into an array that is used again
 * once its pages are cut out, so the memory a read holds is bounded by the threads it was given, not by the
 * dump.
 */
internal suspend fun parallelBzip2(
    input: () -> DumpInput,
    decoders: BlockDecoders,
    threads: Int,
    piece: suspend (ByteArray, Int) -> Unit,
) = coroutineScope {
    val stretches = Channel<BlockStretch>(threads * BLOCKS_AHEAD_PER_THREAD)
    val buffers = BlockBuffers(threads * BLOCKS_AHEAD_PER_THREAD + 1)

    launch(ioDispatcher) {
        try {
            input().use { source ->
                val scanner = BlockScanner()
                val bytes = ByteArray(PIECE)
                while (true) {
                    val count = source.read(bytes)
                    val last = count < bytes.size
                    val ranges = scanner.feed(bytes, count, last)
                    for (index in ranges.starts.indices) {
                        stretches.send(stretchOf(ranges, index, decoders, buffers))
                    }
                    if (last || ranges.gaveUp) break
                    yield()
                }
            }
        } finally {
            stretches.close()
        }
    }

    try {
        BlockChain(buffers::giveBack) { stretches.receiveCatching().getOrNull() }.follow(piece)
    } finally {
        decoders.close()
    }
}

private fun CoroutineScope.stretchOf(
    ranges: BlockRanges,
    index: Int,
    decoders: BlockDecoders,
    buffers: BlockBuffers,
): BlockStretch {
    val start = ranges.starts[index]
    val end = ranges.ends[index]
    val kind = ranges.kinds[index]
    val gaveUp = ranges.gaveUp
    val decoded =
        if (kind == MarkerKind.BLOCK && !gaveUp) async { decoders.decode(ranges.bytes, start, end, buffers) }
        else null
    return BlockStretch(ranges.bytes, start, end, ranges.base + start, kind, decoded, gaveUp)
}

/**
 * Feeds a dump's XML to the splitter it is given, which hands each page it cuts out to the function given
 * with it, as a range of an array that is only good until that function returns.
 */
internal typealias Splitting =
    suspend (splitter: PageSplitter, page: suspend (ByteArray, Int, Int) -> Unit) -> Unit

/** The XML [this] gives, copied into the splitter a piece at a time. */
internal fun Pieces.splitting(): Splitting = { splitter, page ->
    this { bytes, count -> splitter.feedRanges(bytes, count) { array, from, to -> page(array, from, to) } }
}

/** Cuts the XML [splitting] gives into pages, handing each page's range to [page]. */
private suspend fun pagesOf(
    splitting: Splitting,
    revisions: DumpRevisions,
    namespaces: Set<Int>,
    page: suspend (ByteArray, Int, Int) -> Unit,
) {
    val splitter = PageSplitter(revisions = revisions, namespaces = namespaces)
    splitting(splitter, page)
    splitter.finish()
}

/**
 * The XML of the dump file at [path]: bzip2 decoded on [workers] threads where there are several, and
 * anything else read straight into the splitter.
 */
private fun fileSplitting(path: Path, workers: Int): Splitting {
    val compression = compressionOf(path)
    if (compression == Compression.BZIP2 && decodersFor(workers) > 1) {
        val pieces: Pieces = { piece -> decompressedPieces(path, compression, workers, piece) }
        return pieces.splitting()
    }
    if (compression == Compression.GZIP && workers > 1) return inflatingAhead(path)
    return { splitter, page ->
        dumpBytes(path, compression).use { input ->
            while (splitter.read(input) { bytes, from, to -> page(bytes, from, to) }) yield()
        }
    }
}

/** How many inflated pieces of a gzip dump wait for the splitter, beside the one it is splitting. */
private const val INFLATED_AHEAD = 2

/**
 * The XML of the gzip dump at [path], inflated on a coroutine of its own a piece ahead of the splitter. A
 * gzip stream cannot be split, but inflating one piece and splitting the one before can overlap.
 *
 * Damage is thrown once every piece inflated before it has been split, as reading in turn throws it.
 */
private fun inflatingAhead(path: Path): Splitting = { splitter, page ->
    coroutineScope {
        val inflated = Channel<InflatedPiece>(INFLATED_AHEAD)
        val empty = Channel<ByteArray>(INFLATED_AHEAD + 2)
        repeat(INFLATED_AHEAD + 2) {
            val _ = empty.trySend(ByteArray(PIECE))
        }
        var failure: DumpFormatException? = null
        launch(ioDispatcher) {
            try {
                dumpBytes(path, Compression.GZIP).use { input ->
                    while (true) {
                        val bytes = empty.receive()
                        val count = input.read(bytes, 0, bytes.size)
                        if (count == 0) break
                        inflated.send(InflatedPiece(bytes, count))
                    }
                }
            } catch (e: DumpFormatException) {
                failure = e
            } finally {
                inflated.close()
            }
        }
        for (piece in inflated) {
            splitter.feedRanges(piece.bytes, piece.count) { bytes, from, to -> page(bytes, from, to) }
            val _ = empty.trySend(piece.bytes)
        }
        failure?.let { throw it }
    }
}

/** A piece of inflated XML: the first [count] bytes of [bytes]. */
private class InflatedPiece(val bytes: ByteArray, val count: Int)

/**
 * Every page of the dump at [path] handed to [block] by [workers] coroutines, in no particular order.
 *
 * A damaged dump ends the reading rather than the workers, so each page before the damage still reaches
 * [block] before the failure is thrown. The first exception from [block] ends everything at once.
 */
internal suspend fun scanDump(
    path: Path,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
    block: suspend (DumpPage) -> Unit,
) = scanSplitting(fileSplitting(path, workers), workers, namespaces, revisions, block)

/**
 * Every page of the XML [pieces] gives, handed to [block] by [workers] coroutines, in no particular order.
 * One worker reads, parses and runs [block] in turn, with no queue between them.
 */
internal suspend fun scanPieces(
    pieces: Pieces,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
    block: suspend (DumpPage) -> Unit,
) = scanSplitting(pieces.splitting(), workers, namespaces, revisions, block)

/** Every page of the XML [splitting] gives, as [scanPieces] hands them on. */
@OptIn(ExperimentalAtomicApi::class)
private suspend fun scanSplitting(
    splitting: Splitting,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
    block: suspend (DumpPage) -> Unit,
) {
    if (workers == 1) {
        withContext(ioDispatcher) {
            pagesOf(splitting, revisions, namespaces) { bytes, from, to ->
                parsePage(bytes, from, to, namespaces)?.let { block(it) }
            }
        }
        return
    }
    val failure = AtomicReference<DumpFormatException?>(null)
    coroutineScope {
        val batches = Channel<PageBatch>(workers * QUEUED_PER_WORKER)
        launch(ioDispatcher) {
            try {
                batchesOf(splitting, revisions, namespaces, pooled = workers + 2) { batches.send(it) }
            } catch (e: DumpFormatException) {
                val _ = failure.compareAndSet(null, e)
            } finally {
                batches.close()
            }
        }
        repeat(workers) {
            launch(Dispatchers.Default) {
                batches@ for (batch in batches) {
                    try {
                        for (index in 0 until batch.size) {
                            val page =
                                try {
                                    batch.parse(index, namespaces)
                                } catch (e: DumpFormatException) {
                                    val _ = failure.compareAndSet(null, e)
                                    batches.cancel()
                                    break@batches
                                }
                            page?.let { block(it) }
                        }
                    } finally {
                        batch.done()
                    }
                    yield()
                }
            }
        }
    }
    failure.load()?.let { throw it }
}

/**
 * Every page of the dump at [path], decoded by [workers] coroutines and delivered in the dump's order.
 *
 * A failure takes its place in that order, behind each page before the damage.
 */
internal fun dumpFlow(
    path: Path,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Flow<DumpPage> = splittingFlow(fileSplitting(path, workers), workers, namespaces, revisions)

/**
 * Every page of the XML [pieces] gives, decoded by [workers] coroutines and delivered in the dump's order.
 * One worker reads and parses in turn, apart from the collector.
 */
internal fun piecesFlow(
    pieces: Pieces,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Flow<DumpPage> = splittingFlow(pieces.splitting(), workers, namespaces, revisions)

/** Every page of the XML [splitting] gives, as [piecesFlow] delivers them. */
private fun splittingFlow(
    splitting: Splitting,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Flow<DumpPage> {
    if (workers == 1) {
        return flow {
            var failure: DumpFormatException? = null
            val pages = flow {
                try {
                    pagesOf(splitting, revisions, namespaces) { bytes, from, to ->
                        parsePage(bytes, from, to, namespaces)?.let { emit(it) }
                    }
                } catch (e: DumpFormatException) {
                    failure = e
                }
            }
                .flowOn(ioDispatcher)
            emitAll(pages)
            failure?.let { throw it }
        }
    }
    return parallelFlow(splitting, workers, namespaces, revisions)
}

private fun parallelFlow(
    splitting: Splitting,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Flow<DumpPage> = flow {
    coroutineScope {
        val parsed = Channel<Deferred<ParsedBatch>>(workers * QUEUED_PER_WORKER)
        var failure: DumpFormatException? = null
        launch(ioDispatcher) {
            try {
                batchesOf(splitting, revisions, namespaces, pooled = workers + 2) { batch ->
                    parsed.send(async(Dispatchers.Default) { parsedBatch(batch, namespaces) })
                }
            } catch (e: DumpFormatException) {
                failure = e
            } finally {
                parsed.close()
            }
        }
        for (batch in parsed) {
            val done = batch.await()
            for (page in done.pages) emit(page)
            done.failure?.let { throw it }
        }
        failure?.let { throw it }
    }
}

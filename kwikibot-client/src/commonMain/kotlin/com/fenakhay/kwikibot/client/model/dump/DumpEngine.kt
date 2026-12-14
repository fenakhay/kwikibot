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

private const val PIECE = 1 shl 20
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
    fun read(into: ByteArray): Int {
        failure?.let { throw it }
        var filled = 0
        try {
            while (filled < into.size) {
                if (holding.exhausted() && source.readAtMostTo(holding, (into.size - filled).toLong()) < 0)
                    break
                filled += holding.readAtMostTo(into, filled, into.size)
            }
        } catch (e: DumpFormatException) {
            if (filled == 0) throw e
            failure = e
        }
        return filled
    }
}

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
): Sequence<DumpPage> = sequence {
    decompressing(source, compression).use { input ->
        val splitter = PageSplitter(revisions = revisions, namespaces = namespaces)
        val piece = ByteArray(PIECE)
        val reader = PieceReader(input)
        while (true) {
            val count = reader.read(piece)
            if (count == 0) break
            splitter.feed(piece, count) { page -> parsePage(page, namespaces)?.let { yield(it) } }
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
 * order. gzip has no boundaries to split on, so it takes one thread however many are offered.
 */
internal suspend fun decompressedPieces(
    path: Path,
    compression: Compression,
    workers: Int,
    piece: suspend (ByteArray, Int) -> Unit,
) {
    val decoders = decodersFor(workers)
    if (compression == Compression.BZIP2 && decoders > 1) {
        val threads = platformBlockDecoders(decoders) ?: PooledBlockDecoders(decoders)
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
    val gaveUp = ranges.gaveUp && index == ranges.starts.lastIndex
    val decoded =
        if (kind == MarkerKind.BLOCK && !gaveUp) async { decoders.decode(ranges.bytes, start, end, buffers) }
        else null
    return BlockStretch(ranges.bytes, start, end, ranges.base + start, kind, decoded, gaveUp)
}

/** Cuts the XML [pieces] gives into pages, handing each page's bytes to [page]. */
private suspend fun pagesOf(
    pieces: Pieces,
    revisions: DumpRevisions,
    namespaces: Set<Int>,
    page: suspend (ByteArray) -> Unit,
) {
    val splitter = PageSplitter(revisions = revisions, namespaces = namespaces)
    pieces { bytes, count -> splitter.feed(bytes, count) { page(it) } }
    splitter.finish()
}

/** The XML of the dump file at [path], decompressed on [workers] threads where its compression allows. */
private fun filePieces(path: Path, workers: Int): Pieces = { piece ->
    decompressedPieces(path, compressionOf(path), workers, piece)
}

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
) = scanPieces(filePieces(path, workers), workers, namespaces, revisions, block)

/**
 * Every page of the XML [pieces] gives, handed to [block] by [workers] coroutines, in no particular order.
 * One worker reads, parses and runs [block] in turn, with no queue between them.
 */
@OptIn(ExperimentalAtomicApi::class)
internal suspend fun scanPieces(
    pieces: Pieces,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
    block: suspend (DumpPage) -> Unit,
) {
    if (workers == 1) {
        withContext(ioDispatcher) {
            pagesOf(pieces, revisions, namespaces) { slice ->
                parsePage(slice, namespaces)?.let { block(it) }
            }
        }
        return
    }
    val failure = AtomicReference<DumpFormatException?>(null)
    coroutineScope {
        val slices = Channel<ByteArray>(workers * QUEUED_PER_WORKER)
        launch(ioDispatcher) {
            try {
                pagesOf(pieces, revisions, namespaces) { slices.send(it) }
            } catch (e: DumpFormatException) {
                val _ = failure.compareAndSet(null, e)
            } finally {
                slices.close()
            }
        }
        repeat(workers) {
            launch(Dispatchers.Default) {
                for (slice in slices) {
                    val page =
                        try {
                            parsePage(slice, namespaces)
                        } catch (e: DumpFormatException) {
                            val _ = failure.compareAndSet(null, e)
                            slices.cancel()
                            break
                        }
                    page?.let { block(it) }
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
): Flow<DumpPage> = piecesFlow(filePieces(path, workers), workers, namespaces, revisions)

/**
 * Every page of the XML [pieces] gives, decoded by [workers] coroutines and delivered in the dump's order.
 * One worker reads and parses in turn, apart from the collector.
 */
internal fun piecesFlow(
    pieces: Pieces,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Flow<DumpPage> {
    if (workers == 1) {
        return flow {
            var failure: DumpFormatException? = null
            val pages = flow {
                try {
                    pagesOf(pieces, revisions, namespaces) { slice ->
                        parsePage(slice, namespaces)?.let { emit(it) }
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
    return parallelFlow(pieces, workers, namespaces, revisions)
}

private fun parallelFlow(
    pieces: Pieces,
    workers: Int,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
): Flow<DumpPage> = flow {
    coroutineScope {
        val parsed = Channel<Deferred<Result<DumpPage?>>>(workers * QUEUED_PER_WORKER)
        var failure: DumpFormatException? = null
        launch(ioDispatcher) {
            try {
                pagesOf(pieces, revisions, namespaces) { slice ->
                    parsed.send(async(Dispatchers.Default) { parsedOrFailure(slice, namespaces) })
                }
            } catch (e: DumpFormatException) {
                failure = e
            } finally {
                parsed.close()
            }
        }
        for (page in parsed) page.await().getOrThrow()?.let { emit(it) }
        failure?.let { throw it }
    }
}

private fun parsedOrFailure(slice: ByteArray, namespaces: Set<Int>): Result<DumpPage?> =
    try {
        Result.success(parsePage(slice, namespaces))
    } catch (e: DumpFormatException) {
        Result.failure(e)
    }

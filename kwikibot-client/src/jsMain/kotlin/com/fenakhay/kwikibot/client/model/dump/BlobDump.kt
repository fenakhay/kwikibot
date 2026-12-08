package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.internal.WebWorkerPort
import com.fenakhay.kwikibot.client.internal.WorkerPool
import com.fenakhay.kwikibot.client.model.Compression
import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.DumpSiteInfo
import kotlin.js.Promise
import kotlinx.coroutines.async
import kotlinx.coroutines.await
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.yield
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.w3c.files.Blob

private const val BLOB_PIECE = 1 shl 20
private const val FIRST_SITEINFO_READ = 1 shl 20
private const val SITEINFO_GROWTH = 4
private const val GZIP_LOOKAHEAD = 1 shl 20
private const val GZIP_STEP = 1 shl 16

/** The bytes of [blob] from [start] to [end]. */
internal suspend fun blobBytes(blob: Blob, start: Double, end: Double): ByteArray {
    val buffer = blob.asDynamic().slice(start, end).arrayBuffer().unsafeCast<Promise<ArrayBuffer>>().await()
    return Int8Array(buffer).unsafeCast<ByteArray>()
}

/** A [Blob]'s bytes, read a slice at a time so that only what is being worked on is held. */
internal class BlobInput(private val blob: Blob) : DumpInput {
    private var position = 0.0

    override suspend fun read(into: ByteArray): Int {
        var filled = 0
        val size = blob.size.toDouble()
        while (filled < into.size && position < size) {
            val end = minOf(size, position + (into.size - filled))
            val chunk = blobBytes(blob, position, end)
            into.asDynamic().set(chunk, filled)
            filled += chunk.size
            position += chunk.size
        }
        return filled
    }

    override fun close() = Unit
}

/**
 * The XML of the dump in [blob], compressed as [compression] says. bzip2 is decoded on Web Workers that
 * [createWorker] starts, [workers] of them, or on this thread a block at a time without it. gzip is decoded
 * on one such worker, or on this thread without one.
 */
internal fun blobPieces(
    blob: Blob,
    compression: Compression,
    workers: Int,
    createWorker: (() -> dynamic)?,
): Pieces = { piece ->
    when (compression) {
        Compression.NONE ->
            BlobInput(blob).use { input ->
                val bytes = ByteArray(BLOB_PIECE)
                while (true) {
                    val count = input.read(bytes)
                    if (count == 0) break
                    piece(bytes, count)
                    yield()
                }
            }
        Compression.BZIP2 -> {
            val threads = if (createWorker == null) 1 else workers
            val decoders =
                if (createWorker == null) PooledBlockDecoders(1)
                else WorkerBlockDecoders(WorkerPool(workers) { WebWorkerPort(createWorker()) })
            parallelBzip2({ BlobInput(blob) }, decoders, threads, piece)
        }
        Compression.GZIP ->
            if (createWorker == null) gunzipBlob(blob, piece)
            else WorkerPool(1) { WebWorkerPort(createWorker()) }.use { gunzipOnWorker(blob, it, piece) }
    }
}

/**
 * The gzip data in [blob], decoded on this thread by [GzipSource], which reads it as Wikimedia writes it,
 * concatenated members and all, where the runtime's `DecompressionStream` stops at the first member.
 *
 * [GzipSource] reads its input as it needs it, and a slice of a Blob comes only asynchronously, so the input
 * is kept [GZIP_LOOKAHEAD] ahead and each read asks for [GZIP_STEP] bytes: deflate never takes much more than
 * twice its output in input, so a read cannot run short before the input has really ended.
 */
private suspend fun gunzipBlob(blob: Blob, piece: suspend (ByteArray, Int) -> Unit) {
    val compressed = Buffer()
    val input = BlobInput(blob)
    val chunk = ByteArray(GZIP_LOOKAHEAD)
    var ended = false
    val output = Buffer()
    val bytes = ByteArray(GZIP_STEP)
    GzipSource(compressed).use { gzip ->
        while (true) {
            while (!ended && compressed.size < GZIP_LOOKAHEAD) {
                val count = input.read(chunk)
                if (count == 0) ended = true else compressed.write(chunk, 0, count)
            }
            if (gzip.readAtMostTo(output, GZIP_STEP.toLong()) < 0) break
            while (!output.exhausted()) {
                val count = output.readAtMostTo(bytes, 0, bytes.size)
                piece(bytes, count)
            }
            yield()
        }
    }
}

/** The name of the job that decodes the next part of a gzip stream. */
internal const val GZIP_PART = "gzip-part"

/** The gzip streams a worker is decoding, by the number the main thread gave each. */
private val gzipStreams = HashMap<Int, GzipStream>()

private var nextGzipStream = 0

/** One gzip stream being decoded on a worker: what has arrived of it, and the decoder reading that. */
private class GzipStream {
    val compressed = Buffer()
    val source = GzipSource(compressed)
    var ended = false
}

/**
 * Decodes the next part of the gzip stream [message] names, on a worker: appends `bytes` to what it holds,
 * and answers with as much as can be decoded while [GZIP_LOOKAHEAD] remains ahead, or all of it once the
 * message says the input has ended. A stream that fails is answered with its error's code and message.
 */
internal fun gzipPart(message: dynamic): Pair<dynamic, Array<dynamic>> {
    val id = message.stream as Int
    val stream = gzipStreams.getOrPut(id) { GzipStream() }
    val answer: dynamic = js("({})")
    try {
        val bytes = message.bytes.unsafeCast<ByteArray>()
        stream.compressed.write(bytes, 0, bytes.size)
        if (message.last == true) stream.ended = true
        val step = Buffer()
        val parts = ArrayList<ByteArray>()
        var done = false
        while (!done && (stream.ended || stream.compressed.size >= GZIP_LOOKAHEAD)) {
            done = stream.source.readAtMostTo(step, GZIP_STEP.toLong()) < 0
            if (!step.exhausted()) parts += step.readByteArray()
        }
        val decoded = ByteArray(parts.sumOf { it.size })
        var at = 0
        for (part in parts) {
            part.copyInto(decoded, at)
            at += part.size
        }
        answer.output = decoded
        answer.done = done
        if (done) gzipStreams.remove(id)
        return Pair(answer, arrayOf(decoded.unsafeCast<Int8Array>().buffer))
    } catch (e: DumpFormatException) {
        gzipStreams.remove(id)
        answer.dumpError = e.code.name
        answer.message = e.message
        return Pair(answer, emptyArray())
    }
}

/**
 * The gzip data in [blob], decoded on the one worker of [pool] a slice at a time while this thread cuts pages
 * from the slice before.
 */
private suspend fun gunzipOnWorker(blob: Blob, pool: WorkerPool, piece: suspend (ByteArray, Int) -> Unit) =
    coroutineScope {
        val stream = nextGzipStream++
        val input = BlobInput(blob)
        val chunk = ByteArray(GZIP_LOOKAHEAD)
        suspend fun send(): dynamic {
            val count = input.read(chunk)
            val bytes = chunk.copyOf(count)
            val message: dynamic = js("({})")
            message.stream = stream
            message.bytes = bytes
            message.last = count < chunk.size
            return pool.run(GZIP_PART, message, arrayOf(bytes.unsafeCast<Int8Array>().buffer))
                ?: throw IOException("the worker decoding gzip stopped")
        }
        var next = async { send() }
        var done = false
        while (!done) {
            val answer = next.await()
            val code = answer.dumpError as String?
            if (code != null) {
                throw DumpFormatException(DumpFormatException.Code.valueOf(code), answer.message as String)
            }
            done = answer.done == true
            if (!done) next = async { send() }
            val output = answer.output.unsafeCast<ByteArray>()
            if (output.isNotEmpty()) piece(output, output.size)
        }
    }

/** The pages of the dump in [blob], in its order, read as [blobPieces] reads it. */
internal fun blobFlow(
    blob: Blob,
    compression: Compression,
    namespaces: Set<Int>,
    revisions: DumpRevisions,
    workers: Int,
    createWorker: (() -> dynamic)?,
): Flow<DumpPage> = piecesFlow(blobPieces(blob, compression, workers, createWorker), 1, namespaces, revisions)

/**
 * What the dump in [blob] says about its wiki, reading only as much of its start as that takes: a slice, and
 * a larger one each time the siteinfo runs past it.
 */
internal suspend fun blobSiteInfo(blob: Blob, compression: Compression): DumpSiteInfo? {
    val size = blob.size.toDouble()
    var read = minOf(size, FIRST_SITEINFO_READ.toDouble())
    while (true) {
        val bytes = blobBytes(blob, 0.0, read)
        try {
            return readSiteInfo(Buffer().apply { write(bytes, 0, bytes.size) }, compression)
        } catch (e: DumpFormatException) {
            if (e.code != DumpFormatException.Code.UNEXPECTED_EOF || read >= size) throw e
            read = minOf(size, read * SITEINFO_GROWTH)
        }
    }
}

/**
 * The pages of the multistream dump in [dump] that [titles] and [pageIds] ask for, through its index in
 * [index], reading only the streams that hold them.
 */
internal fun blobLookup(
    dump: Blob,
    index: Blob,
    indexCompression: Compression,
    titles: Collection<String>,
    pageIds: Collection<Long>,
    workers: Int,
    createWorker: (() -> dynamic)?,
): Flow<DumpPage> =
    lookupFlow(
        size = dump.size.toLong(),
        siteInfo = { blobSiteInfo(dump, Compression.BZIP2) },
        index = blobPieces(index, indexCompression, workers, createWorker),
        stream = { start, end -> blobBytes(dump, start.toDouble(), end.toDouble()) },
        titles = titles,
        pageIds = pageIds,
        workers = 1,
    )

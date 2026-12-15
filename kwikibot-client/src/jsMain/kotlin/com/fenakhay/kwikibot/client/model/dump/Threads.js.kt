@file:Suppress("MagicNumber", "TooGenericExceptionCaught")

package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.internal.NodeWorkerPort
import com.fenakhay.kwikibot.client.internal.WorkerJobs
import com.fenakhay.kwikibot.client.internal.WorkerPool
import com.fenakhay.kwikibot.client.internal.nodeWorkerOptions
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSource
import kotlinx.io.files.FileNotFoundException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.khronos.webgl.Int8Array

private val utf8: dynamic = js("new TextDecoder('utf-8', { ignoreBOM: true })")

@Suppress("UNUSED_PARAMETER", "UnusedParameter")
private fun subarray(bytes: ByteArray, start: Int, end: Int): dynamic = js("bytes.subarray(start, end)")

internal actual fun decodeUtf8(bytes: ByteArray, start: Int, end: Int): String =
    utf8.decode(subarray(bytes, start, end)) as String

/** A built-in Node module, or `null` outside Node. */
internal fun nodeModule(name: String): dynamic {
    val process: dynamic = js("typeof process === 'undefined' ? null : process")
    return if (process == null || process.getBuiltinModule == undefined) null
    else process.getBuiltinModule(name)
}

/**
 * A file read a chunk at a time on Node. kotlinx-io's own source reads the whole file into memory at its
 * first read, and refuses one over 2 GiB, where a dump's size begins.
 */
internal actual fun openDumpFile(path: Path): RawSource {
    val fs = nodeModule("fs") ?: return SystemFileSystem.source(path)
    return NodeFileSource(fs, path.toString())
}

private const val FILE_CHUNK = 1 shl 20

/** The file at [path], read with Node's `readSync` straight into the array its bytes are wanted in. */
internal actual fun openDumpBytes(path: Path): ByteInput {
    val fs = nodeModule("fs") ?: return SourceBytes(SystemFileSystem.source(path))
    return NodeFileSource(fs, path.toString())
}

private class NodeFileSource(private val fs: dynamic, private val path: String) : RawSource, ByteInput {
    private val chunk = ByteArray(FILE_CHUNK)
    private var closed = false
    private val descriptor: dynamic =
        try {
            fs.openSync(path, "r")
        } catch (e: Throwable) {
            if (e.asDynamic().code == "ENOENT") throw FileNotFoundException("no such file: $path")
            throw IOException("failed to open $path", e)
        }

    override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
        check(!closed) { "the source is closed" }
        if (byteCount == 0L) return 0
        val wanted = minOf(byteCount, FILE_CHUNK.toLong()).toInt()
        val read =
            try {
                fs.readSync(descriptor, chunk, 0, wanted, null) as Int
            } catch (e: Throwable) {
                throw IOException("failed to read $path", e)
            }
        if (read == 0) return -1
        sink.write(chunk, 0, read)
        return read.toLong()
    }

    override fun read(into: ByteArray, offset: Int, length: Int): Int {
        check(!closed) { "the source is closed" }
        var filled = 0
        while (filled < length) {
            val read =
                try {
                    fs.readSync(descriptor, into, offset + filled, length - filled, null) as Int
                } catch (e: Throwable) {
                    throw IOException("failed to read $path", e)
                }
            if (read == 0) break
            filled += read
        }
        return filled
    }

    override fun close() {
        if (closed) return
        closed = true
        fs.closeSync(descriptor)
    }
}

/**
 * This module's own file, for a worker to load, or `null` when a worker cannot be given it: a worker runs all
 * of the file it is given, and once this code is bundled that file is the whole of the bot.
 */
private val ownFile: String? =
    ownModuleFile(
        js("typeof __filename === 'undefined' ? null : __filename"),
        js("typeof module === 'undefined' ? null : module"),
    )

private const val OWN_FILE_NAME = "kwikibot-root-kwikibot-client.js"

/**
 * [file] when it is this module's file and nothing more, going by Node's own [module] object, which only a
 * file Node loaded by itself has, and by the name the package gives it. A bundler replaces `module` with its
 * own, and one that concatenates files does not keep the name. Otherwise `null`.
 */
internal fun ownModuleFile(file: dynamic, module: dynamic): String? {
    if (jsTypeOf(file) != "string" || module == null || module.filename != file) return null
    val path = file.unsafeCast<String>()
    return path.takeIf { it.substringAfterLast('/').substringAfterLast('\\') == OWN_FILE_NAME }
}

/**
 * Gives kotlinx-io, which finds Node's modules by evaluating `require`, something to find them with where
 * this has been bundled as an ES module and there is none. It answers only for Node's built-in modules.
 */
private fun requireForBundledModule() {
    val builtins: dynamic = js("typeof process === 'undefined' ? null : process")
    val missing = js("eval('typeof require')") == "undefined"
    if (!missing || builtins == null || builtins.getBuiltinModule == undefined) return
    val require = { name: String ->
        builtins.getBuiltinModule(name) ?: throw IllegalArgumentException("cannot find module '$name'")
    }
    val descriptor: dynamic = js("({ enumerable: false, configurable: true, writable: true })")
    descriptor.value = require
    js("Object").defineProperty(js("globalThis"), "require", descriptor)
}

/**
 * Sees that modules can be found, and lets workers decode bzip2 blocks and gzip. Runs as this module loads.
 */
@Suppress("DEPRECATION", "unused")
@OptIn(ExperimentalStdlibApi::class)
@EagerInitialization
private val workerSetup: Unit = run {
    requireForBundledModule()
    val decoder by lazy { Bzip2BlockDecoder() }
    WorkerJobs.register(BZIP2_BLOCK) { message -> answerBlock(decoder, message) }
    WorkerJobs.register(GZIP_PART, ::gzipPart)
}

/** The name of the job that decodes one bzip2 block. */
internal const val BZIP2_BLOCK = "bzip2-block"

/**
 * The answer to one block a worker is sent, and what it transfers: the decoded bytes, moved rather than
 * copied, or nothing for a range that holds no whole block.
 */
internal fun answerBlock(decoder: Bzip2BlockDecoder, message: dynamic): Pair<dynamic, Array<dynamic>> {
    val bytes = message.bytes.unsafeCast<ByteArray>()
    val decoded =
        decoder.decodeRange(
            bytes,
            (message.start as Double).toLong(),
            (message.end as Double).toLong(),
            MAX_AHEAD_OUTPUT,
        )
    val answer: dynamic = js("({})")
    if (decoded == null) return Pair(answer, emptyArray<dynamic>())
    answer.output = decoded.output
    answer.endBit = decoded.endBit.toDouble()
    answer.crc = decoded.crc
    return Pair(answer, arrayOf(decoded.output.unsafeCast<Int8Array>().buffer))
}

/**
 * Decodes blocks on Node's worker threads. Where there are no worker threads, as in a browser, or this is not
 * in a file of its own to give them, as in a bundle, there is nothing to offer, and blocks are decoded on the
 * main thread.
 */
internal actual fun platformBlockDecoders(workers: Int): BlockDecoders? {
    val threads = nodeModule("worker_threads") ?: return null
    val file = ownFile ?: return null
    if (threads.isMainThread != true) return null
    val options = nodeWorkerOptions()
    return WorkerBlockDecoders(WorkerPool(workers) { NodeWorkerPort(newWorker(threads, file, options)) })
}

@Suppress("UNUSED_PARAMETER", "UnusedParameter")
private fun newWorker(threads: dynamic, file: String, options: dynamic): dynamic =
    js("new threads.Worker(file, options)")

/**
 * Decodes blocks on the workers of [pool], sending each its block's bytes and taking the decoded ones back
 * without copying either. A block a worker could not decode is decoded on the main thread instead, which
 * gives the same answer or the true failure.
 */
internal class WorkerBlockDecoders(private val pool: WorkerPool) : BlockDecoders {
    override suspend fun decode(bytes: ByteArray, start: Long, end: Long): DecodedRange? {
        val first = (start ushr 3).toInt()
        val last = minOf(((end + 7) ushr 3).toInt(), bytes.size)
        val slice = bytes.copyOfRange(first, last)
        val message: dynamic = js("({})")
        message.bytes = slice
        message.start = (start - first * 8L).toDouble()
        message.end = (end - first * 8L).toDouble()
        val answer =
            pool.run(BZIP2_BLOCK, message, arrayOf(slice.unsafeCast<Int8Array>().buffer)) ?: return null
        val output = answer.output?.unsafeCast<ByteArray>() ?: return null
        return DecodedRange(output, (answer.endBit as Double).toLong() + first * 8L, answer.crc as Int)
    }

    override fun close() = pool.close()
}

package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.internal.ioDispatcher
import com.fenakhay.kwikibot.client.internal.temporaryDirectory
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readTo
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.indexOf
import kotlinx.io.readString

/**
 * Holds an answer streamed from a service until it is read back a line at a time, so that a large answer is
 * never held as one string. Closing it lets go of what it held.
 *
 * A service that misbehaves cannot fill the disk or the heap through it: an answer over a gigabyte, or a line
 * over 64 KiB, which no list of titles has, is raised as an [IOException].
 *
 * ```
 * spool("petscan").use { spooled ->
 *     client.prepareGet(url).execute { spooled.fill(it.bodyAsChannel()) }
 *     spooled.lines().forEach(::println)
 * }
 * ```
 */
public interface Spool : AutoCloseable {
    /** Copies everything [channel] has into the spool, once, before [lines] is called. */
    public suspend fun fill(channel: ByteReadChannel)

    /** What [fill] copied, a line at a time and without the line breaks. Single-pass. */
    public fun lines(): Sequence<String>
}

/**
 * A spool for this platform: a temporary file named after [prefix] where there is a filesystem to rely on,
 * and memory on JavaScript, where a browser has none.
 */
public expect fun spool(prefix: String): Spool

/**
 * A spool in a file of its own under the system's temporary directory, deleted when the spool is closed. Its
 * name is random, so nothing can be put at it beforehand.
 */
internal class FileSpool(prefix: String) : Spool {
    private val path = Path(temporaryDirectory, "$prefix-${Uuid.random()}")
    private var reading: Source? = null

    override suspend fun fill(channel: ByteReadChannel) {
        withContext(ioDispatcher) { SystemFileSystem.sink(path).buffered().use { channel.readBounded(it) } }
    }

    override fun lines(): Sequence<String> {
        val source = SystemFileSystem.source(path).buffered().also { reading = it }
        return generateSequence { source.boundedLine() }
    }

    override fun close() {
        reading?.close()
        SystemFileSystem.delete(path, mustExist = false)
    }
}

/** A spool in memory. */
internal class MemorySpool : Spool {
    private val buffer = Buffer()

    override suspend fun fill(channel: ByteReadChannel) {
        channel.readBounded(buffer)
    }

    override fun lines(): Sequence<String> = generateSequence { buffer.boundedLine() }

    override fun close() {
        buffer.clear()
    }
}

/** Copies this channel into [sink], refusing an answer longer than [MAX_SPOOLED] bytes. */
private suspend fun ByteReadChannel.readBounded(sink: RawSink) {
    val copied = readTo(sink, MAX_SPOOLED + 1)
    if (copied > MAX_SPOOLED) throw IOException("the answer is longer than $MAX_SPOOLED bytes")
}

/** The next line without its line break, or `null` at the end, refusing one longer than [MAX_LINE] bytes. */
private fun Source.boundedLine(): String? {
    if (exhausted()) return null
    val end = indexOf('\n'.code.toByte(), 0, MAX_LINE + 1)
    if (end < 0) {
        if (request(MAX_LINE + 1)) throw IOException("a line of the answer is longer than $MAX_LINE bytes")
        return readString().removeSuffix("\r")
    }
    val line = readString(end)
    skip(1)
    return line.removeSuffix("\r")
}

private const val MAX_SPOOLED = 1L shl 30
private const val MAX_LINE = 64L * 1024

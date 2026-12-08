@file:Suppress("MagicNumber")

package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.internal.ioDispatcher
import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.DumpSiteInfo
import com.fenakhay.kwikibot.model.title.Title
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.files.Path

/** The most compressed bytes one stream of a multistream dump may take: a hundred pages, compressed. */
internal const val MAX_STREAM_BYTES = 256L shl 20

private const val STREAM_PIECE = 1 shl 16
private const val MAX_DIGITS = 18
private const val NEWLINE = '\n'.code.toByte()
private const val COLON = ':'.code.toByte()

/**
 * The streams of a multistream dump that hold the pages asked for, and the ids of those pages.
 *
 * @property starts where each stream starts in the dump, rising.
 * @property ends where each ends: where the next stream in the index starts, or the end of the dump.
 * @property pageIds the ids of the pages wanted, among those the streams hold.
 */
internal class StreamMatches(val starts: LongArray, val ends: LongArray, val pageIds: Set<Long>)

/**
 * Reads a multistream dump's index, `offset:id:title` a line, as it arrives in pieces, and keeps the streams
 * holding the pages whose title is in [titles] or whose id is in [ids].
 *
 * A title is compared only when its length in bytes is one a wanted title has, so the millions of lines of a
 * large wiki's index are passed over without being decoded.
 *
 * @param titles the titles wanted, as the index writes them.
 * @param ids the ids of the pages wanted.
 * @param size the length of the dump, past which no stream may start.
 */
internal class IndexReader(
    private val titles: Set<String>,
    private val ids: Set<Long>,
    private val size: Long,
) {
    private val lengths = titles.mapTo(HashSet()) { it.encodeToByteArray().size }
    private var line = ByteArray(1 shl 10)
    private var lineLength = 0
    private var previousOffset = -1L
    private var previousWanted = false
    private val starts = ArrayList<Long>()
    private val ends = ArrayList<Long>()
    private val matched = HashSet<Long>()

    /** Takes the next [count] bytes of the index. */
    fun feed(bytes: ByteArray, count: Int) {
        var from = 0
        while (from < count) {
            var newline = from
            while (newline < count && bytes[newline] != NEWLINE) newline++
            if (newline == count) {
                hold(bytes, from, count)
                return
            }
            if (lineLength == 0) {
                readLine(bytes, from, newline)
            } else {
                hold(bytes, from, newline)
                readLine(line, 0, lineLength)
                lineLength = 0
            }
            from = newline + 1
        }
    }

    /** Says the index has ended, and gives what it matched. */
    fun finish(): StreamMatches {
        if (lineLength > 0) {
            readLine(line, 0, lineLength)
            lineLength = 0
        }
        if (previousWanted) end(size)
        return StreamMatches(starts.toLongArray(), ends.toLongArray(), matched)
    }

    private fun hold(bytes: ByteArray, from: Int, to: Int) {
        val count = to - from
        if (lineLength + count > line.size) {
            if (lineLength + count > MAX_LINE)
                corrupt("a line of the multistream index is longer than any title")
            line = line.copyOf(maxOf(line.size * 2, lineLength + count))
        }
        bytes.copyInto(line, lineLength, from, to)
        lineLength += count
    }

    private fun readLine(bytes: ByteArray, start: Int, endOfLine: Int) {
        var end = endOfLine
        if (end > start && bytes[end - 1] == '\r'.code.toByte()) end--
        if (end == start) return
        val offsetEnd = number(bytes, start, end)
        val offset = digits(bytes, start, offsetEnd)
        val idEnd = number(bytes, offsetEnd + 1, end)
        val id = digits(bytes, offsetEnd + 1, idEnd)
        val titleStart = idEnd + 1

        if (offset != previousOffset) {
            if (offset < previousOffset) {
                corrupt("the multistream index goes back from $previousOffset to $offset")
            }
            if (offset >= size)
                corrupt("the multistream index names a stream at $offset, past the dump's end")
            if (previousWanted) end(offset)
            previousOffset = offset
            previousWanted = false
        }

        val wanted =
            id in ids || (end - titleStart) in lengths && bytes.decodeToString(titleStart, end) in titles
        if (!wanted) return
        val _ = matched.add(id)
        if (!previousWanted) {
            starts += offset
            previousWanted = true
        }
    }

    /** Where the number starting at [start] ends, at its `:`. */
    private fun number(bytes: ByteArray, start: Int, end: Int): Int {
        var at = start
        while (at < end && bytes[at] != COLON) at++
        if (at == end || at == start || at - start > MAX_DIGITS) {
            corrupt("a line of the multistream index is not offset:id:title")
        }
        return at
    }

    private fun digits(bytes: ByteArray, start: Int, end: Int): Long {
        var value = 0L
        for (at in start until end) {
            val digit = bytes[at] - '0'.code.toByte()
            if (digit !in 0..9) corrupt("a line of the multistream index is not offset:id:title")
            value = value * 10 + digit
        }
        return value
    }

    private fun end(at: Long) {
        val start = starts.last()
        if (at - start > MAX_STREAM_BYTES) {
            corrupt("the multistream index names a stream from $start to $at, longer than any stream can be")
        }
        ends += at
    }

    private companion object {
        const val MAX_LINE = 1 shl 16
    }
}

/**
 * [titles] as the dump's index writes them: parsed and formatted with the namespaces in [siteInfo], or only
 * with underscores made spaces when there is none. A title that cannot be one, or names another wiki, is left
 * out.
 */
internal fun indexTitles(titles: Collection<String>, siteInfo: DumpSiteInfo?): Set<String> {
    if (titles.isEmpty()) return emptySet()
    val namespaces = siteInfo?.namespaceMap
    return titles.mapNotNullTo(HashSet()) { raw ->
        if (namespaces == null) {
            raw.replace('_', ' ').trim().ifEmpty { null }
        } else {
            runCatching { Title.parse(raw, namespaces) }
                .getOrNull()
                ?.let { it as? Title.Local }
                ?.let { namespaces.format(it.copy(fragment = null)) }
        }
    }
}

/** The stream of [file] from [start] to [end]. */
private fun streamOf(file: RandomAccessDump, start: Long, end: Long): ByteArray {
    val compressed = ByteArray((end - start).toInt())
    file.readFully(start, compressed, compressed.size)
    return compressed
}

/** The pages wanted in one [compressed] stream of a multistream dump: those whose id is in [ids]. */
internal fun streamPages(compressed: ByteArray, ids: Set<Long>): List<DumpPage> {
    val splitter = PageSplitter(revisions = DumpRevisions.LATEST, fragment = true)
    val pages = ArrayList<DumpPage>()
    Bzip2Source(Buffer().apply { write(compressed, 0, compressed.size) }).use { input ->
        val reader = PieceReader(input)
        val piece = ByteArray(STREAM_PIECE)
        while (true) {
            val count = reader.read(piece)
            if (count == 0) break
            splitter.feed(piece, count) { slice ->
                parsePage(slice, emptySet())?.takeIf { it.pageId in ids }?.let(pages::add)
            }
        }
    }
    splitter.finish()
    return pages
}

/** What [titles] and [pageIds] ask for in the index at [index] of the dump at [dump], read on this thread. */
private fun matchesOnThisThread(
    dump: Path,
    index: Path,
    titles: Collection<String>,
    pageIds: Collection<Long>,
    size: Long,
): StreamMatches {
    val reader = IndexReader(wantedTitles(dump, titles), pageIds.toSet(), size)
    decompressing(openDumpFile(index), compressionOf(index)).use { input ->
        val pieces = PieceReader(input)
        val piece = ByteArray(1 shl 20)
        while (true) {
            val count = pieces.read(piece)
            if (count == 0) break
            reader.feed(piece, count)
        }
    }
    return reader.finish()
}

private fun wantedTitles(dump: Path, titles: Collection<String>): Set<String> =
    if (titles.isEmpty()) emptySet()
    else indexTitles(titles, readSiteInfo(openDumpFile(dump), compressionOf(dump)))

/**
 * The pages of a multistream dump that [titles] and [pageIds] ask for, in the dump's order, on this thread.
 */
internal fun multistreamPages(
    dump: Path,
    index: Path,
    titles: Collection<String>,
    pageIds: Collection<Long>,
): Sequence<DumpPage> = sequence {
    openRandomAccess(dump).use { file ->
        val matches = matchesOnThisThread(dump, index, titles, pageIds, file.size)
        for (stream in matches.starts.indices) {
            val compressed = streamOf(file, matches.starts[stream], matches.ends[stream])
            yieldAll(streamPages(compressed, matches.pageIds))
        }
    }
}

/**
 * The pages of a multistream dump that [titles] and [pageIds] ask for, in the dump's order: the index decoded
 * on [workers] threads, and the streams holding them decoded as many at once.
 */
internal fun multistreamFlow(
    dump: Path,
    index: Path,
    titles: Collection<String>,
    pageIds: Collection<Long>,
    workers: Int,
): Flow<DumpPage> = flow {
    openRandomAccess(dump).use { file ->
        val lookup =
            lookupFlow(
                size = file.size,
                siteInfo = { readSiteInfo(openDumpFile(dump), compressionOf(dump)) },
                index = { piece -> decompressedPieces(index, compressionOf(index), workers, piece) },
                stream = { start, end -> streamOf(file, start, end) },
                titles = titles,
                pageIds = pageIds,
                workers = workers,
            )
        emitAll(lookup)
    }
}

/**
 * The pages of a multistream dump of [size] bytes that [titles] and [pageIds] ask for, in the dump's order,
 * whatever holds the dump: [siteInfo] reads its siteinfo, [index] gives its index's text, and [stream] its
 * bytes between two positions. The streams wanted are decoded [workers] at once.
 */
internal fun lookupFlow(
    size: Long,
    siteInfo: suspend () -> DumpSiteInfo?,
    index: Pieces,
    stream: suspend (start: Long, end: Long) -> ByteArray,
    titles: Collection<String>,
    pageIds: Collection<Long>,
    workers: Int,
): Flow<DumpPage> = flow {
    val wanted =
        if (titles.isEmpty()) emptySet() else indexTitles(titles, withContext(ioDispatcher) { siteInfo() })
    val reader = IndexReader(wanted, pageIds.toSet(), size)
    withContext(ioDispatcher) { index { bytes, count -> reader.feed(bytes, count) } }
    val matches = reader.finish()
    coroutineScope {
        val streams = Channel<Deferred<List<DumpPage>>>(workers * QUEUED_PER_WORKER)
        launch {
            try {
                for (at in matches.starts.indices) {
                    val compressed =
                        withContext(ioDispatcher) { stream(matches.starts[at], matches.ends[at]) }
                    streams.send(async(Dispatchers.Default) { streamPages(compressed, matches.pageIds) })
                }
            } finally {
                streams.close()
            }
        }
        for (pages in streams) pages.await().forEach { emit(it) }
    }
}

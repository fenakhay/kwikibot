package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.NotCoverable
import com.fenakhay.kwikibot.client.model.dump.compressionOf
import com.fenakhay.kwikibot.client.model.dump.corrupt
import com.fenakhay.kwikibot.client.model.dump.dumpFlow
import com.fenakhay.kwikibot.client.model.dump.multistreamFlow
import com.fenakhay.kwikibot.client.model.dump.multistreamPages
import com.fenakhay.kwikibot.client.model.dump.readSiteInfo
import com.fenakhay.kwikibot.client.model.dump.scanDump
import com.fenakhay.kwikibot.client.model.dump.sequentialPages
import com.fenakhay.kwikibot.model.MwTimestamp
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.zip.GZIPInputStream
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamReader
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.inputStream
import kotlin.io.path.name
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.io.Source
import kotlinx.io.files.Path as KxPath
import kotlinx.io.files.SystemFileSystem
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

/**
 * Reads a MediaWiki XML dump without holding it in memory.
 *
 * On `kotlinx.io.files.Path` and [Source] this is the reader every platform shares, as the common declaration
 * says: [scan] and [flow] decode on as many threads as they are given, a dump that says it is in anything but
 * UTF-8 is refused, and a truncated or corrupt one throws a
 * [com.fenakhay.kwikibot.client.model.dump.DumpFormatException] after every whole page before the damage.
 *
 * ```
 * XmlDump.pages(Path("enwiktionary-latest-pages-articles.xml.bz2"), namespaces = setOf(0))
 *     .forEach { … }
 * ```
 *
 * **The deprecated members on `java.nio.file.Path` and `InputStream`** keep the older reader, the JDK's StAX
 * parser with commons-compress, and work as they did. A path's compression is read from its name, a stream is
 * read as plain XML, and [scan] on a path decompresses on one thread unless a multistream dump has its
 * `-index.txt.bz2` beside it. A DTD is refused here too, and the limits the JDK puts on entities are lifted,
 * since a large dump passes them on its own. Damage throws whatever StAX or commons-compress throws, not a
 * `DumpFormatException`.
 */
@Suppress("DEPRECATION")
public actual object XmlDump {

    /** See the common declaration. */
    public actual fun pages(
        path: KxPath,
        namespaces: Set<Int>,
        revisions: DumpRevisions,
    ): Sequence<DumpPage> = sequence {
        yieldAll(sequentialPages(path, namespaces, revisions))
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
        path: KxPath,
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
        path: KxPath,
        namespaces: Set<Int>,
        workers: Int,
        revisions: DumpRevisions,
    ): Flow<DumpPage> {
        require(workers > 0) { "a flow needs at least one worker" }
        return dumpFlow(path, workers, namespaces, revisions)
    }

    /** See the common declaration. */
    public actual fun siteInfo(path: KxPath): DumpSiteInfo? =
        readSiteInfo(SystemFileSystem.source(path), compressionOf(path))

    /** See the common declaration. */
    public actual fun siteInfo(source: Source, compression: Compression): DumpSiteInfo? =
        readSiteInfo(source, compression)

    /** See the common declaration. */
    public actual fun pages(
        dump: KxPath,
        index: KxPath,
        titles: Collection<String>,
        pageIds: Collection<Long>,
    ): Sequence<DumpPage> = multistreamPages(dump, index, titles, pageIds)

    /** See the common declaration. */
    public actual fun flow(
        dump: KxPath,
        index: KxPath,
        titles: Collection<String>,
        pageIds: Collection<Long>,
        workers: Int,
    ): Flow<DumpPage> {
        require(workers > 0) { "a flow needs at least one worker" }
        return multistreamFlow(dump, index, titles, pageIds, workers)
    }

    /** The pages of a dump file. */
    @Deprecated(
        "Paths are kotlinx-io's now, and this reader runs on the JVM alone. " +
            "Deprecated since kwikibot 1.5.0, to be removed in 2.0.0.",
        ReplaceWith("pages(kotlinx.io.files.Path(path.toString()), emptySet(), DumpRevisions.FIRST)"),
    )
    public fun pages(path: Path): Sequence<DumpPage> = pages(path, emptySet())

    /**
     * The pages of a dump file in [namespaces], or every page when it is empty.
     *
     * The file is opened when the sequence is first read, not when this is called, and closed when it is read
     * to the end. A sequence abandoned midway leaves it open until it is collected; [scan] does not.
     */
    @Deprecated(
        "Paths are kotlinx-io's now, and this reader runs on the JVM alone. " +
            "Deprecated since kwikibot 1.5.0, to be removed in 2.0.0.",
        ReplaceWith("pages(kotlinx.io.files.Path(path.toString()), namespaces, DumpRevisions.FIRST)"),
    )
    public fun pages(path: Path, namespaces: Set<Int>): Sequence<DumpPage> = sequence {
        open(path).use { input -> yieldAll(read(input, namespaces)) }
    }

    /** The pages of a dump read from [input], which is closed when the sequence ends. */
    @Deprecated(
        "Paths are kotlinx-io's now, and this reader runs on the JVM alone. " +
            "Deprecated since kwikibot 1.5.0, to be removed in 2.0.0.",
        ReplaceWith(
            "pages(input.asSource().buffered(), emptySet(), revisions = DumpRevisions.FIRST)",
            "kotlinx.io.asSource",
            "kotlinx.io.buffered",
        ),
    )
    public fun pages(input: InputStream): Sequence<DumpPage> = pages(input, emptySet())

    /** The pages of a dump read from [input] in [namespaces], or every page when it is empty. */
    @Deprecated(
        "Paths are kotlinx-io's now, and this reader runs on the JVM alone. " +
            "Deprecated since kwikibot 1.5.0, to be removed in 2.0.0.",
        ReplaceWith(
            "pages(input.asSource().buffered(), namespaces, revisions = DumpRevisions.FIRST)",
            "kotlinx.io.asSource",
            "kotlinx.io.buffered",
        ),
    )
    public fun pages(input: InputStream, namespaces: Set<Int>): Sequence<DumpPage> = sequence {
        input.use { yieldAll(read(it, namespaces)) }
    }

    /**
     * Hands every page of a dump in [namespaces] to [block], on [workers] coroutines at once.
     *
     * One reader decompresses and parses while the workers run [block], so a bot whose work per page is the
     * slow part keeps every core busy. A multistream dump with its `-index.txt.bz2` beside it goes further:
     * its streams are independent, so each worker decompresses its own and decompression is shared out too.
     *
     * Pages are handed out in no particular order. The file is closed when the scan ends, however it ends,
     * and the first exception from [block] ends it.
     */
    @Deprecated(
        "Paths are kotlinx-io's now, and this reader runs on the JVM alone. " +
            "Deprecated since kwikibot 1.5.0, to be removed in 2.0.0.",
        ReplaceWith(
            "scan(kotlinx.io.files.Path(path.toString()), namespaces, workers, DumpRevisions.FIRST, block)"
        ),
    )
    public suspend fun scan(
        path: Path,
        workers: Int = Runtime.getRuntime().availableProcessors(),
        namespaces: Set<Int> = emptySet(),
        block: suspend (DumpPage) -> Unit,
    ) {
        require(workers > 0) { "a scan needs at least one worker" }
        val offsets = if (workers > 1) multistreamOffsets(path) else null
        if (offsets != null) {
            scanStreams(path, offsets, workers, namespaces, block)
        } else {
            scanOne(path, workers, namespaces, block)
        }
    }

    /** One reader feeding [workers] through a bounded queue, so a slow worker holds the reader back. */
    private suspend fun scanOne(
        path: Path,
        workers: Int,
        namespaces: Set<Int>,
        block: suspend (DumpPage) -> Unit,
    ) = coroutineScope {
        val queue = Channel<DumpPage>(workers * QUEUED_PER_WORKER)
        launch(Dispatchers.IO) {
            try {
                open(path).use { input -> for (page in read(input, namespaces)) queue.send(page) }
            } finally {
                queue.close()
            }
        }
        repeat(workers) { launch(Dispatchers.Default) { for (page in queue) block(page) } }
    }

    /** Each worker decompressing and reading whole streams of a multistream dump, between [offsets]. */
    private suspend fun scanStreams(
        path: Path,
        offsets: LongArray,
        workers: Int,
        namespaces: Set<Int>,
        block: suspend (DumpPage) -> Unit,
    ) = coroutineScope {
        val streams = Channel<LongRange>(Channel.UNLIMITED)
        val end = path.fileSize()
        offsets.forEachIndexed { index, start ->
            streams.trySend(start until (offsets.getOrNull(index + 1) ?: end))
        }
        streams.close()

        FileChannel.open(path, StandardOpenOption.READ).use { file ->
            coroutineScope {
                repeat(workers) {
                    launch(Dispatchers.Default) {
                        for (range in streams) {
                            for (page in read(stream(file, range), namespaces)) block(page)
                        }
                    }
                }
            }
        }
    }

    /**
     * One stream of a multistream dump, decompressed and made a document: each holds up to a hundred `<page>`
     * elements and nothing around them. The dump's closing tag is in a stream of its own at the end, which
     * the last range takes in. A stream that decompresses to more than [MAX_STREAM_TEXT] bytes is refused as
     * a [DumpFormatException] rather than held.
     */
    private fun stream(file: FileChannel, range: LongRange): InputStream {
        val xml =
            BZip2CompressorInputStream(ByteArrayInputStream(readRange(file, range)), true)
                .use { input ->
                    val text = input.readNBytes(maxStreamText + 1)
                    if (text.size > maxStreamText)
                        corrupt("a stream at ${range.first} holds over $maxStreamText bytes")
                    String(text, StandardCharsets.UTF_8)
                }
                .trimEnd()
                .removeSuffix(DUMP_CLOSE)
        return "$DUMP_OPEN$xml$DUMP_CLOSE".byteInputStream(StandardCharsets.UTF_8)
    }

    /** The bytes of [range] of [file], which [multistreamOffsets] has checked the file holds. */
    @NotCoverable(
        "only a dump that shrinks while it is read ends before a range its own size was checked against"
    )
    private fun readRange(file: FileChannel, range: LongRange): ByteArray {
        val bytes = ByteBuffer.allocate(Math.toIntExact(range.last - range.first + 1))
        while (bytes.hasRemaining()) {
            val read = file.read(bytes, range.first + bytes.position())
            check(read >= 0) { "the dump ends inside a stream that starts at ${range.first}" }
        }
        return bytes.array()
    }

    /**
     * Where each stream of a multistream dump starts, from the index Wikimedia publishes beside it, or `null`
     * when there is no index.
     *
     * The index has one line per page, `offset:id:title`; up to a hundred pages share each offset. An index
     * whose offsets do not rise, run past the end of the dump or leave a stream over [MAX_STREAM_BYTES] is
     * refused as a [DumpFormatException] before anything is read by it.
     */
    private fun multistreamOffsets(path: Path): LongArray? {
        val name = path.name
        if (!name.endsWith(MULTISTREAM_SUFFIX, ignoreCase = true)) return null
        val index = path.resolveSibling(name.dropLast(MULTISTREAM_SUFFIX.length) + INDEX_SUFFIX)
        if (!index.exists()) return null

        val offsets = ArrayList<Long>()
        val text = BZip2CompressorInputStream(BufferedInputStream(index.inputStream()), true)
        BufferedReader(InputStreamReader(text, StandardCharsets.UTF_8)).useLines { lines ->
            for (line in lines) {
                val offset = line.substringBefore(':').toLongOrNull() ?: continue
                if (offsets.isEmpty() || offsets.last() != offset) offsets += offset
            }
        }
        if (offsets.isEmpty()) return null
        val ends = offsets.drop(1) + path.fileSize()
        offsets.zip(ends).forEach { [start, end] ->
            if (start !in 0..<end || end - start > MAX_STREAM_BYTES) {
                corrupt(
                    "the multistream index names a stream from $start to $end, which the dump cannot hold"
                )
            }
        }
        return offsets.toLongArray()
    }

    /** The dump at [path], decompressed by what its name says it is. */
    private fun open(path: Path): InputStream {
        val input = BufferedInputStream(path.inputStream(), BUFFER)
        val name = path.name.lowercase()
        return when {
            name.endsWith(".bz2") -> BZip2CompressorInputStream(input, true)
            name.endsWith(".gz") -> GZIPInputStream(input, BUFFER)
            else -> input
        }
    }

    /** The pages of the dump on [input], which the caller closes. */
    private fun read(input: InputStream, namespaces: Set<Int>): Sequence<DumpPage> = sequence {
        val reader = FACTORY.get().createXMLStreamReader(input)
        try {
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT && reader.localName == PAGE) {
                    readPage(reader, namespaces)?.let { yield(it) }
                }
            }
        } finally {
            reader.close()
        }
    }

    /**
     * Reads one `<page>` element, or passes over it when it is in a namespace not asked for.
     *
     * Only the first revision is kept. A current-pages dump has exactly one; a full-history dump has
     * thousands per page, and holding them all in a single object is not what any caller of this wants —
     * later revisions are skipped rather than merged over the first.
     *
     * A dump puts a page's namespace before its text, so an unwanted page goes unread. A dump that ends
     * mid-page is truncated, and gives no page to report.
     */
    private fun readPage(reader: XMLStreamReader, namespaces: Set<Int>): DumpPage? {
        val page = PageBuilder()

        while (true) {
            when (reader.next()) {
                XMLStreamConstants.START_ELEMENT -> {
                    page.startElement(reader)
                    if (page.namespaceRead && namespaces.isNotEmpty() && page.namespace !in namespaces) {
                        skipPage(reader)
                        return null
                    }
                }
                XMLStreamConstants.END_ELEMENT -> {
                    if (reader.localName == PAGE) return page.build()
                    page.endElement(reader.localName)
                }
                else -> Unit
            }
        }
    }

    /** Moves past the end of the page being read, reading nothing in it. */
    private fun skipPage(reader: XMLStreamReader) {
        var depth = 1
        while (depth > 0) {
            when (reader.next()) {
                XMLStreamConstants.START_ELEMENT -> depth++
                XMLStreamConstants.END_ELEMENT -> depth--
            }
        }
    }

    /** Accumulates the fields of one page as the parser walks over them. */
    private class PageBuilder {
        private var title = ""
        var namespace = 0
            private set

        var namespaceRead = false
            private set

        private var pageId = 0L
        private var revisionId = 0L
        private var text = ""
        private var timestamp: Instant? = null
        private var contributor: String? = null
        private var comment: String? = null
        private var isRedirect = false
        private var redirectTarget: String? = null

        private var inRevision = false
        private var inContributor = false
        private var revisionsSeen = 0

        /**
         * Takes in the element [reader] is at. Everything after the first revision belongs to a version that
         * is not requested and is passed over. A page and its revision both have an `<id>`, and which one it
         * is depends on where the parser is, not on the element name.
         */
        fun startElement(reader: XMLStreamReader) {
            if (revisionsSeen > 0 && reader.localName != REVISION) return

            when (reader.localName) {
                REVISION -> inRevision = true
                "redirect" -> {
                    isRedirect = true
                    redirectTarget = reader.getAttributeValue(null, "title")
                }

                "contributor" -> inContributor = true
                "id" -> {
                    val id = reader.elementText.trim().toLongOrNull() ?: 0L
                    when {
                        inContributor -> Unit
                        inRevision -> revisionId = id
                        else -> pageId = id
                    }
                }

                "ns" -> {
                    namespace = reader.elementText.trim().toIntOrNull() ?: 0
                    namespaceRead = true
                }

                else -> textElement(reader.localName, reader)
            }
        }

        /** The elements whose value is simply their text. */
        private fun textElement(name: String, reader: XMLStreamReader) {
            when (name) {
                "title" -> title = reader.elementText
                "timestamp" -> timestamp = MwTimestamp.parseOrNull(reader.elementText)
                "username",
                "ip" -> contributor = reader.elementText
                "comment" -> comment = reader.elementText
                "text" -> text = reader.elementText
                else -> Unit
            }
        }

        fun endElement(name: String) {
            if (name == "contributor") inContributor = false
            if (name == REVISION) {
                inRevision = false
                revisionsSeen++
            }
        }

        fun build() =
            DumpPage(
                title = title,
                namespace = namespace,
                pageId = pageId,
                revisionId = revisionId,
                text = text,
                timestamp = timestamp,
                contributor = contributor,
                comment = comment,
                isRedirect = isRedirect,
                redirectTarget = redirectTarget,
            )
    }

    private const val PAGE = "page"
    private const val REVISION = "revision"
    private const val BUFFER = 1 shl 16
    private const val QUEUED_PER_WORKER = 4
    private const val MULTISTREAM_SUFFIX = ".xml.bz2"
    private const val INDEX_SUFFIX = "-index.txt.bz2"
    private const val DUMP_OPEN = "<mediawiki>"
    private const val DUMP_CLOSE = "</mediawiki>"

    /** The most compressed bytes one stream of a multistream dump may take: a hundred pages, compressed. */
    private const val MAX_STREAM_BYTES = 256L shl 20

    /** The most one stream may decompress to. */
    private const val MAX_STREAM_TEXT = 1 shl 30

    /** The most one stream of a multistream dump may decompress to: [MAX_STREAM_TEXT], or less in a test. */
    internal var maxStreamText: Int = MAX_STREAM_TEXT

    /**
     * The JDK's limits on entities. Each `&amp;`, `&lt;` or other predefined entity in a dump counts one
     * towards the total size limit, fifty million by default, which a large dump passes on its own. Zero
     * lifts each one.
     *
     * Set on this reader's own factory rather than as the system properties of the same names, which every
     * XML parser the program built afterwards would read.
     */
    private val ENTITY_LIMITS =
        listOf(
            "jdk.xml.entityExpansionLimit",
            "jdk.xml.totalEntitySizeLimit",
            "jdk.xml.maxGeneralEntitySizeLimit",
            "jdk.xml.entityReplacementLimit",
        )

    /** One factory per thread: a factory is not promised to be thread-safe, and [scan] reads on several. */
    private val FACTORY: ThreadLocal<XMLInputFactory> = ThreadLocal.withInitial(::factory)

    /**
     * A factory for reading a dump, which is untrusted input. Entity expansion and external references are
     * how an XML parser is induced to read the rest of the filesystem, so neither is allowed; with neither,
     * the size limits protect against nothing a dump can do, and [ENTITY_LIMITS] are lifted.
     */
    private fun factory(): XMLInputFactory =
        XMLInputFactory.newInstance().apply {
            setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
            setProperty(XMLInputFactory.SUPPORT_DTD, false)
            for (limit in ENTITY_LIMITS) {
                val _ = runCatching { setProperty(limit, "0") }
            }
        }
}

/** How many threads there are to work on. */
public actual fun availableWorkers(): Int = Runtime.getRuntime().availableProcessors()

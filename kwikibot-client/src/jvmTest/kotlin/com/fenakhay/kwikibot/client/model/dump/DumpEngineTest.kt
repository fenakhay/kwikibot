package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.Compression
import com.fenakhay.kwikibot.client.model.DumpFixtures
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.write

/**
 * What the engine does with several workers that one worker never meets: a platform's own block decoders,
 * pieces from elsewhere than a file, pages too large for an array, and damage met by a worker.
 */
class DumpEngineTest {

    private fun file(name: String, bytes: ByteArray): Path {
        val path = Path(temporaryDirectory("engine"), name)
        SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
        return path
    }

    private fun page(title: String, text: String = title) =
        "<page><title>$title</title><ns>0</ns><id>1</id><revision><id>2</id><text>$text</text></revision></page>"

    @Test
    fun `blocks are decoded on the platform's own decoders when it has them`() = runTest {
        val path = file("streams.xml.bz2", DumpFixtures.bzip2Streams)
        val expected =
            Bzip2Source(Buffer().apply { write(DumpFixtures.bzip2Streams) }).buffered().readByteArray()
        val out = Buffer()
        var asked = 0

        decompressedPieces(
            path,
            Compression.BZIP2,
            workers = 2,
            { bytes, count -> out.write(bytes, 0, count) },
        ) {
            asked++
            val pooled = PooledBlockDecoders(it)
            object : BlockDecoders by pooled {
                override suspend fun decode(bytes: ByteArray, start: Long, end: Long, buffers: BlockBuffers) =
                    super.decode(bytes, start, end, buffers)
            }
        }

        out.readByteArray().contentEquals(expected) shouldBe true
        asked shouldBe 1
    }

    @Test
    fun `pages from pieces given by hand are scanned and flowed by several workers`() = runTest {
        val xml = "<mediawiki>${page("A")}${page("B")}${page("C")}</mediawiki>".encodeToByteArray()
        val pieces: Pieces = { piece -> piece(xml, xml.size) }
        val lock = Mutex()
        val scanned = mutableListOf<String>()

        scanPieces(pieces, 2, emptySet(), DumpRevisions.LATEST) { lock.withLock { scanned += it.title } }

        scanned.sorted() shouldBe listOf("A", "B", "C")
        piecesFlow(pieces, 2, emptySet(), DumpRevisions.LATEST).toList().map { it.title } shouldBe
            listOf("A", "B", "C")
    }

    @Test
    fun `a page a worker cannot read ends a scan of several workers`() = runTest {
        val path = file("bad.xml", "<mediawiki>${page("A")}${page("&nope;")}</mediawiki>".encodeToByteArray())

        assertFailsWith<DumpFormatException> { XmlDump.scan(path, workers = 2) {} }.code shouldBe
            DumpFormatException.Code.BAD_DATA
    }

    @Test
    fun `a damaged gzip dump read ahead by several workers fails once what came before is split`() = runTest {
        val members = DumpFixtures.gzipMembers
        val path = file("cut.xml.gz", members.copyOf(members.size - 3))

        assertFailsWith<DumpFormatException> { XmlDump.flow(path, workers = 2).toList() }
    }

    @Test
    fun `pages longer than the arrays pages are kept in and a dump of none are read by several workers`() =
        runTest {
            val long = "x".repeat(3 shl 20)
            val path =
                file(
                    "long.xml",
                    "<mediawiki>${page("A")}${page("B", long)}${page("C")}</mediawiki>".encodeToByteArray(),
                )
            val lock = Mutex()
            val lengths = mutableMapOf<String, Int>()

            XmlDump.scan(path, workers = 2) { lock.withLock { lengths[it.title] = it.text.length } }

            lengths shouldBe mapOf("A" to 1, "B" to long.length, "C" to 1)
            XmlDump.flow(path, workers = 2).toList().map { it.title } shouldBe listOf("A", "B", "C")
            val none = file("none.xml", "<mediawiki></mediawiki>".encodeToByteArray())
            XmlDump.scan(none, workers = 2) { error("there is no page") }
        }
}

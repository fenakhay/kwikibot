@file:Suppress("DEPRECATION")

package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.model.dump.DumpFormatException
import com.sun.management.UnixOperatingSystemMXBean
import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.zip.GZIPOutputStream
import kotlin.io.path.Path
import kotlin.io.path.outputStream
import kotlin.io.path.writeBytes
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path as KotlinxPath
import kotlinx.io.files.SystemFileSystem
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream

/**
 * Dumps as Wikimedia publishes them: compressed, split into streams, and too large for the JDK's defaults.
 */
class XmlDumpFileTest {

    private val directory: Path = Files.createTempDirectory("kwikibot-dump")

    private val header =
        """<mediawiki xmlns="http://www.mediawiki.org/xml/export-0.11/" version="0.11">
          <siteinfo><sitename>Wiktionary</sitename></siteinfo>
        """

    private fun page(
        id: Int,
        namespace: Int = 0,
        text: String = "page $id",
        redirect: String? = null,
    ): String =
        """
          <page>
            <title>${if (namespace == 0) "" else "Talk:"}page $id</title>
            <ns>$namespace</ns>
            <id>$id</id>
            ${redirect?.let { """<redirect title="$it" />""" }.orEmpty()}
            <revision><id>${id * 10}</id><text xml:space="preserve">$text</text></revision>
          </page>
        """

    private fun bzip2(text: String): ByteArray =
        ByteArrayOutputStream()
            .also { out -> BZip2CompressorOutputStream(out).use { it.write(text.toByteArray()) } }
            .toByteArray()

    @Test
    fun `a bzip2 dump is read as Wikimedia publishes it`() {
        val file = directory.resolve("dump.xml.BZ2")
        file.writeBytes(bzip2(header + page(1) + page(2) + "</mediawiki>"))

        XmlDump.pages(file).map { it.pageId }.toList() shouldBe listOf(1L, 2L)
    }

    @Test
    fun `a gzip dump is read too`() {
        val file = directory.resolve("dump.xml.gz")
        GZIPOutputStream(file.outputStream()).use {
            it.write((header + page(1) + "</mediawiki>").toByteArray())
        }

        XmlDump.pages(file).single().text shouldBe "page 1"
    }

    private fun gzip(text: String): ByteArray =
        ByteArrayOutputStream()
            .also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }
            .toByteArray()

    @Test
    fun `every member of a gzip made of thousands is read wherever they fall against the reads`() {
        val file = KotlinxPath(directory.resolve("members.xml.gz").toString())
        val pages = 5000
        SystemFileSystem.sink(file).buffered().use { sink ->
            sink.write(gzip(header))
            for (id in 1..pages) sink.write(
                gzip(page(id, text = "page $id ${Random(id).nextInt().toString().repeat(id % 90)}"))
            )
            sink.write(gzip("</mediawiki>"))
        }

        XmlDump.pages(file).count() shouldBe pages
    }

    /**
     * Unix counts the descriptors left open. Windows does not, but it refuses to delete a file that is still
     * open, so the file is deleted after each refusal.
     */
    @Test
    fun `a gzip file that is no gzip is closed once refused`() {
        val path = directory.resolve("not.xml.gz")
        val unix = ManagementFactory.getOperatingSystemMXBean() as? UnixOperatingSystemMXBean
        val before = unix?.openFileDescriptorCount ?: 0L

        repeat(100) {
            path.writeBytes("an error page, not a dump".toByteArray())
            assertFailsWith<DumpFormatException> { XmlDump.pages(KotlinxPath(path.toString())).toList() }
            Files.delete(path)
        }

        if (unix != null) (unix.openFileDescriptorCount - before < 50) shouldBe true
    }

    @Test
    fun `pages outside the namespaces asked for are passed over`() {
        val file = directory.resolve("dump.xml")
        file.writeBytes((header + page(1) + page(2, namespace = 1) + page(3) + "</mediawiki>").toByteArray())

        XmlDump.pages(file, setOf(0)).map { it.pageId }.toList() shouldBe listOf(1L, 3L)
        XmlDump.pages(file, setOf(1)).map { it.title }.toList() shouldBe listOf("Talk:page 2")
        XmlDump.pages(file).count() shouldBe 3
    }

    @Test
    fun `a redirect says where it points`() {
        val dump = header + page(1, redirect = "Talk:mountain") + page(2) + "</mediawiki>"

        val pages = XmlDump.pages(dump.byteInputStream()).toList()

        pages[0].isRedirect shouldBe true
        pages[0].redirectTarget shouldBe "Talk:mountain"
        pages[1].redirectTarget shouldBe null
    }

    @Test
    fun `a dump file is not opened until its pages are read`() {
        val missing = XmlDump.pages(Path("no-such-dump.xml"))

        assertFailsWith<java.nio.file.NoSuchFileException> { missing.first() }
    }

    @Test
    fun `a scan hands every page to its workers in any order`() {
        runBlocking {
            val file = directory.resolve("dump.xml.bz2")
            file.writeBytes(
                bzip2(header + (1..50).joinToString("") { page(it, namespace = it % 2) } + "</mediawiki>")
            )
            val seen = Collections.synchronizedList(mutableListOf<Long>())

            XmlDump.scan(file, workers = 4, namespaces = setOf(0)) { seen += it.pageId }

            seen.sorted() shouldBe (2L..50L step 2).toList()
        }
    }

    /**
     * The dump is written as Wikimedia writes it: the header in a stream of its own, a hundred pages to each
     * stream after that, and the closing tag in a stream of its own at the end.
     */
    @Test
    fun `a multistream dump with its index is read stream by stream in parallel`() {
        runBlocking {
            val file = directory.resolve("wiki-pages-articles-multistream.xml.bz2")
            val index = directory.resolve("wiki-pages-articles-multistream-index.txt.bz2")

            val streams = mutableListOf(bzip2(header))
            val lines = StringBuilder()
            var offset = streams.first().size.toLong()
            for (chunk in (1..250).chunked(100)) {
                val bytes = bzip2(chunk.joinToString("") { page(it) })
                chunk.forEach { lines.append("$offset:$it:page $it\n") }
                streams += bytes
                offset += bytes.size
            }
            streams += bzip2("</mediawiki>\n")
            file.outputStream().use { out -> streams.forEach(out::write) }
            index.writeBytes(bzip2(lines.toString()))

            val seen = Collections.synchronizedList(mutableListOf<Long>())
            XmlDump.scan(file, workers = 3) { seen += it.pageId }

            seen.sorted() shouldBe (1L..250L).toList()
            XmlDump.pages(file).count() shouldBe 250
        }
    }

    @Test
    fun `a scan needs a worker and by default has one for each processor`() {
        val file = directory.resolve("dump.xml")
        file.writeBytes((header + page(1) + page(2) + "</mediawiki>").toByteArray())
        val seen = Collections.synchronizedList(mutableListOf<Long>())

        assertFailsWith<IllegalArgumentException> { runBlocking { XmlDump.scan(file, workers = 0) {} } }
        runBlocking { XmlDump.scan(file) { seen += it.pageId } }

        seen.sorted() shouldBe listOf(1L, 2L)
    }

    @Test
    fun `a multistream index is passed over by one worker and where it names no offset at all`() {
        runBlocking {
            val file = directory.resolve("lone-multistream.xml.bz2")
            file.writeBytes(bzip2(header + page(1) + page(2) + "</mediawiki>"))
            directory.resolve("lone-multistream-index.txt.bz2").writeBytes(bzip2("not an offset\n"))
            val seen = Collections.synchronizedList(mutableListOf<Long>())

            XmlDump.scan(file, workers = 1) { seen += it.pageId }
            XmlDump.scan(file, workers = 2) { seen += it.pageId }

            seen.sorted() shouldBe listOf(1L, 1L, 2L, 2L)
        }
    }

    @Test
    fun `a line of a multistream index with no offset is skipped`() {
        runBlocking {
            val file = directory.resolve("skipping-multistream.xml.bz2")
            val first = bzip2(header)
            val pages = bzip2(page(1) + page(2))
            file.outputStream().use { out -> listOf(first, pages, bzip2("</mediawiki>")).forEach(out::write) }
            directory
                .resolve("skipping-multistream-index.txt.bz2")
                .writeBytes(bzip2("garbled\n${first.size}:1:page 1\n${first.size}:2:page 2\n"))
            val seen = Collections.synchronizedList(mutableListOf<Long>())

            XmlDump.scan(file, workers = 2) { seen += it.pageId }

            seen.sorted() shouldBe listOf(1L, 2L)
        }
    }

    @Test
    fun `an index whose offsets go back or past the end is refused before anything is allocated`() {
        runBlocking {
            val file = directory.resolve("lying-multistream.xml.bz2")
            val first = bzip2(header)
            val pages = bzip2(page(1) + page(2))
            file.outputStream().use { out -> listOf(first, pages, bzip2("</mediawiki>")).forEach(out::write) }
            val index = directory.resolve("lying-multistream-index.txt.bz2")

            for (offsets in
                listOf(
                    "${first.size + 5}\n${first.size}\n",
                    "${first.size}\n${Long.MAX_VALUE / 2}\n",
                    "-1\n",
                )) {
                index.writeBytes(
                    bzip2(offsets.lines().filter { it.isNotEmpty() }.joinToString("") { "$it:1:x\n" })
                )

                assertFailsWith<DumpFormatException> { XmlDump.scan(file, workers = 2) {} }
            }
        }
    }

    @Test
    fun `a stream of a multistream dump that decompresses to more than any holds is refused`() {
        runBlocking {
            val file = directory.resolve("swollen-multistream.xml.bz2")
            val first = bzip2(header)
            val pages = bzip2(page(1) + page(2))
            file.outputStream().use { out -> listOf(first, pages, bzip2("</mediawiki>")).forEach(out::write) }
            directory
                .resolve("swollen-multistream-index.txt.bz2")
                .writeBytes(bzip2("${first.size}:1:page 1\n"))
            val limit = XmlDump.maxStreamText
            XmlDump.maxStreamText = 64

            try {
                assertFailsWith<DumpFormatException> { XmlDump.scan(file, workers = 2) {} }.message shouldBe
                    "a stream at ${first.size} holds over 64 bytes"
            } finally {
                XmlDump.maxStreamText = limit
            }
        }
    }

    @Test
    fun `an exception in a worker ends the scan and is thrown`() {
        val file = directory.resolve("dump.xml")
        file.writeBytes((header + page(1) + page(2) + "</mediawiki>").toByteArray())

        assertFailsWith<IllegalStateException> {
            runBlocking { XmlDump.scan(file, workers = 2) { error("worker failed on ${it.pageId}") } }
        }
    }

    /** Fifty-one million `&amp;`, past the fifty million the JDK stops at, generated as the dump is read. */
    @Test
    fun `a dump with more entities than the JDK allows by default is read to the end`() {
        val pages = 5_100
        val text = "&amp;".repeat(10_000)
        val dump = GeneratedDump(header, page(1, text = text), pages, "</mediawiki>")

        var read = 0
        XmlDump.pages(dump).forEach {
            read++
            if (read == 1) it.text.length shouldBe 10_000
        }

        read shouldBe pages
    }

    /** A dump of [count] copies of [page], made as it is read. */
    private class GeneratedDump(header: String, page: String, private val count: Int, footer: String) :
        InputStream() {
        private val header = header.toByteArray()
        private val page = page.toByteArray()
        private val footer = footer.toByteArray()
        private var part = 0
        private var copies = 0
        private var position = 0

        private fun current(): ByteArray? =
            when {
                part == 0 -> header
                part == 1 && copies < count -> page
                part == 1 -> {
                    part = 2
                    footer
                }
                part == 2 -> footer
                else -> null
            }

        override fun read(): Int {
            val single = ByteArray(1)
            return if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xff
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val bytes = current() ?: return -1
            val taken = minOf(length, bytes.size - position)
            System.arraycopy(bytes, position, buffer, offset, taken)
            position += taken
            if (position == bytes.size) {
                position = 0
                when (part) {
                    0 -> part = 1
                    1 -> copies++
                    else -> part = 3
                }
            }
            return taken
        }
    }
}

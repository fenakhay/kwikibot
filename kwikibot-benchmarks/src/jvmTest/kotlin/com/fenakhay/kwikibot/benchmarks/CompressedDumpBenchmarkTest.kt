package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertFailsWith

class CompressedDumpBenchmarkTest {

    private val benchmark = CompressedDumpBenchmark().apply { write() }

    @Test
    fun `the dump reads the same compressed either way and on any number of workers`() {
        val pages = Corpus.pages.size * DumpFiles.COPIES
        benchmark.gzipPages() shouldBe pages
        benchmark.bzip2Pages() shouldBe pages
        benchmark.gzipFourWorkers() shouldBe pages
        benchmark.gzipFlowFourWorkers() shouldBe pages
        benchmark.bzip2FourWorkers() shouldBe pages
    }

    @Test
    fun `a dump written afresh reads as every page it was written with, plain and compressed`() {
        val name = "dump-benchmark-fresh-${System.nanoTime()}"
        val plain = DumpFiles.written("$name.xml", revisions = 2)
        val gzip = compressed(File(plain.toString()), "$name.xml.gz") { GZIPOutputStream(it) }
        try {
            val pages = Corpus.pages.size * DumpFiles.COPIES
            XmlDump.pages(plain, revisions = DumpRevisions.ALL).count() shouldBe pages * 2
            XmlDump.pages(gzip).count() shouldBe pages
            DumpFiles.written("$name.xml", revisions = 2) shouldBe plain
        } finally {
            File(plain.toString()).delete()
            File(gzip.toString()).delete()
        }
    }

    @Test
    fun `a compressed dump that cannot be put in place says so`() {
        val name = "dump-benchmark-blocked-${System.nanoTime()}.xml.gz"
        val blocking = File(CORPUS_DIRECTORY, name)
        val plain = File(DumpFiles.written(DumpFiles.PLAIN, revisions = 1).toString())
        try {
            assertFailsWith<IllegalStateException> {
                    compressed(plain, name) { out ->
                        blocking.mkdirs()
                        GZIPOutputStream(out)
                    }
                }
                .message shouldBe "failed to write $blocking"
        } finally {
            blocking.delete()
            File(CORPUS_DIRECTORY)
                .listFiles { file -> file.name.startsWith("$name.") }
                .orEmpty()
                .forEach { it.delete() }
        }
    }

    @Test
    fun `a full dump written afresh reads as every page with every field`() {
        val full = DumpFiles.full("dump-benchmark-full-fresh-${System.nanoTime()}.xml")
        try {
            val pages = XmlDump.pages(full).toList()
            pages.size shouldBe Corpus.pages.size * DumpFiles.COPIES
            pages.all { it.timestamp != null && it.model == "wikitext" } shouldBe true
        } finally {
            File(full.toString()).delete()
        }
    }

    @Test
    fun `the dumps other platforms read are written by the JVM, and no others`() {
        main()
        for (name in listOf(DumpFiles.HISTORY, DumpFiles.FULL, DumpFiles.GZIP, DumpFiles.BZIP2)) {
            File(CORPUS_DIRECTORY, name).exists() shouldBe true
        }
        assertFailsWith<IllegalStateException> { compressedDump("dump-benchmark.xml.zst") }
    }
}

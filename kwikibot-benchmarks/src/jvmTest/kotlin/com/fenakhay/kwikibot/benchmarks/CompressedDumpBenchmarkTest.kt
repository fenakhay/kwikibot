package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.zip.GZIPOutputStream
import kotlin.test.Test

class CompressedDumpBenchmarkTest {

    private val benchmark = CompressedDumpBenchmark().apply { write() }

    @Test
    fun `the dump reads the same compressed either way and on any number of workers`() {
        val pages = Corpus.pages.size * DumpBenchmark.COPIES
        benchmark.gzipPages() shouldBe pages
        benchmark.bzip2Pages() shouldBe pages
        benchmark.bzip2FourWorkers() shouldBe pages
    }

    @Test
    fun `a dump written afresh reads as every page it was written with, plain and compressed`() {
        val name = "dump-benchmark-fresh-${System.nanoTime()}"
        val plain = DumpBenchmark.written("$name.xml", revisions = 2)
        val gzip = benchmark.compressed(File(plain.toString()), "$name.xml.gz") { GZIPOutputStream(it) }
        try {
            val pages = Corpus.pages.size * DumpBenchmark.COPIES
            XmlDump.pages(plain, revisions = DumpRevisions.ALL).count() shouldBe pages * 2
            XmlDump.pages(gzip).count() shouldBe pages
            DumpBenchmark.written("$name.xml", revisions = 2) shouldBe plain
        } finally {
            File(plain.toString()).delete()
            File(gzip.toString()).delete()
        }
    }
}

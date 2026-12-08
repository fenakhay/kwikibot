package com.fenakhay.kwikibot.benchmarks

import io.kotest.matchers.shouldBe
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
}

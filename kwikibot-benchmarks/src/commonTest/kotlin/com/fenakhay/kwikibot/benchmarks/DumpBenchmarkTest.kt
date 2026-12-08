package com.fenakhay.kwikibot.benchmarks

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class DumpBenchmarkTest {

    private val benchmark = DumpBenchmark().apply { write() }

    private val pages = Corpus.pages.size * DumpBenchmark.COPIES

    @Test
    fun `every way of reading the dump reads every page of it`() {
        benchmark.pages() shouldBe pages
        benchmark.pagesFirstRevision() shouldBe pages
        benchmark.scanOneWorker() shouldBe pages
        benchmark.flowOneWorker() shouldBe pages
        benchmark.scanFourWorkers() shouldBe pages
    }

    @Test
    fun `the history dump gives one revision a page or every revision`() {
        benchmark.historyLatest() shouldBe pages
        benchmark.historyAll() shouldBe pages * DumpBenchmark.REVISIONS
    }
}

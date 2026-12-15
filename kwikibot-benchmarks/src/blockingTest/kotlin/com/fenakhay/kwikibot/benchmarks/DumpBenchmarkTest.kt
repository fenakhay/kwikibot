package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.XmlDump
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class DumpBenchmarkTest {

    private val benchmark = DumpBenchmark().apply { write() }

    private val pages = Corpus.pages.size * DumpFiles.COPIES

    @Test
    fun `every way of reading the dump reads every page of it`() {
        benchmark.pages() shouldBe pages
        benchmark.pagesFirstRevision() shouldBe pages
        benchmark.scanOneWorker() shouldBe pages
        benchmark.flowOneWorker() shouldBe pages
        benchmark.scanFourWorkers() shouldBe pages
    }

    @Test
    fun `the full dump reads as every page with every field a real dump has`() {
        benchmark.fullPages() shouldBe pages
        benchmark.fullScanFourWorkers() shouldBe pages
        val read = XmlDump.pages(DumpFiles.full()).toList()
        read.count { it.timestamp != null } shouldBe pages
        read.count { it.isTextDeleted } shouldBe pages / 100
        read.count { it.contributorId == null && it.contributor!!.startsWith("192.0.2.") } shouldBe pages / 5
        read.count { it.isMinor } shouldBe pages / 3
        read.first { it.pageId == 100L }.text.first() shouldBe '\u2013'
        read.all {
            it.sha1?.length == 31 && it.model == "wikitext" && it.parentId == it.revisionId - 1
        } shouldBe true
    }

    @Test
    fun `the history dump gives one revision a page or every revision`() {
        benchmark.historyLatest() shouldBe pages
        benchmark.historyAll() shouldBe pages * DumpFiles.REVISIONS
    }
}

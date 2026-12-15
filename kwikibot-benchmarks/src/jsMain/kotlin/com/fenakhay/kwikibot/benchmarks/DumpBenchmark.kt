package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
import kotlin.js.Promise
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.promise
import kotlinx.io.files.Path

/**
 * What reading an XML dump costs on Node, the same suite as on the other platforms, with what runs on
 * coroutines handed back as a promise the harness waits on.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
public class DumpBenchmark {

    private lateinit var dump: Path
    private lateinit var history: Path
    private lateinit var full: Path

    /** Writes the dumps, unless an earlier run already did. */
    @Setup
    public fun write() {
        dump = DumpFiles.written(DumpFiles.PLAIN, revisions = 1)
        history = DumpFiles.written(DumpFiles.HISTORY, revisions = DumpFiles.REVISIONS)
        full = DumpFiles.full()
    }

    /** Every page, on the calling thread. */
    @Benchmark public fun pages(): Int = XmlDump.pages(dump).count()

    /** Every page as its first revision. */
    @Benchmark
    public fun pagesFirstRevision(): Int = XmlDump.pages(dump, revisions = DumpRevisions.FIRST).count()

    /** Every page handed to one worker. */
    @Benchmark public fun scanOneWorker(): Promise<Int> = promised { scanned(dump, workers = 1) }

    /** Every page in order from one worker. */
    @Benchmark public fun flowOneWorker(): Promise<Int> = promised { XmlDump.flow(dump, workers = 1).count() }

    /** Every page handed to four workers. */
    @Benchmark public fun scanFourWorkers(): Promise<Int> = promised { scanned(dump, workers = 4) }

    /** The latest revision of each page of a history dump. */
    @Benchmark public fun historyLatest(): Int = XmlDump.pages(history).count()

    /** Every revision of each page of a history dump. */
    @Benchmark public fun historyAll(): Int = XmlDump.pages(history, revisions = DumpRevisions.ALL).count()

    /** Every page of the full dump, on the calling thread. */
    @Benchmark public fun fullPages(): Int = XmlDump.pages(full).count()

    /** Every page of the full dump handed to four workers. */
    @Benchmark public fun fullScanFourWorkers(): Promise<Int> = promised { scanned(full, workers = 4) }
}

/**
 * What reading the gzip and bzip2 dumps costs on Node, the same suite as on the other platforms, with what
 * runs on coroutines handed back as a promise.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
public class CompressedDumpBenchmark {

    private lateinit var gzip: Path
    private lateinit var bzip2: Path

    /** Finds the compressed dumps the JVM wrote. */
    @Setup
    public fun write() {
        gzip = compressedDump(DumpFiles.GZIP)
        bzip2 = compressedDump(DumpFiles.BZIP2)
    }

    /** Every page of the gzip dump, on the calling thread. */
    @Benchmark public fun gzipPages(): Int = XmlDump.pages(gzip).count()

    /** Every page of the gzip dump handed to four workers. */
    @Benchmark public fun gzipFourWorkers(): Promise<Int> = promised { scanned(gzip, workers = 4) }

    /** Every page of the gzip dump in order, parsed by four workers. */
    @Benchmark
    public fun gzipFlowFourWorkers(): Promise<Int> = promised { XmlDump.flow(gzip, workers = 4).count() }

    /** Every page of the bzip2 dump, on the calling thread. */
    @Benchmark public fun bzip2Pages(): Int = XmlDump.pages(bzip2).count()

    /** Every page of the bzip2 dump, its blocks decoded on four workers. */
    @Benchmark public fun bzip2FourWorkers(): Promise<Int> = promised { scanned(bzip2, workers = 4) }
}

/** How many pages of [path] [XmlDump.scan] hands to [workers] workers. */
internal suspend fun scanned(path: Path, workers: Int): Int {
    var seen = 0
    XmlDump.scan(path, workers = workers) { seen++ }
    return seen
}

@OptIn(DelicateCoroutinesApi::class)
private fun promised(block: suspend () -> Int): Promise<Int> = GlobalScope.promise { block() }

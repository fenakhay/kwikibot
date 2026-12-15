package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.XmlDump
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path

/**
 * What reading [DumpBenchmark]'s dump costs compressed as gzip and as bzip2, on one thread and on four.
 * JavaScript has a twin of this suite, which waits on its coroutines instead of blocking.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
public class CompressedDumpBenchmark {

    private lateinit var gzip: Path
    private lateinit var bzip2: Path

    /** Compresses the dump, unless an earlier run already did. */
    @Setup
    public fun write() {
        gzip = compressedDump(DumpFiles.GZIP)
        bzip2 = compressedDump(DumpFiles.BZIP2)
    }

    /** Every page of the gzip dump, on the calling thread. */
    @Benchmark public fun gzipPages(): Int = XmlDump.pages(gzip).count()

    /** Every page of the gzip dump handed to four workers. */
    @Benchmark public fun gzipFourWorkers(): Int = runBlocking { scanned(gzip, workers = 4) }

    /** Every page of the gzip dump in order, parsed by four workers. */
    @Benchmark public fun gzipFlowFourWorkers(): Int = runBlocking { XmlDump.flow(gzip, workers = 4).count() }

    /** Every page of the bzip2 dump, on the calling thread. */
    @Benchmark public fun bzip2Pages(): Int = XmlDump.pages(bzip2).count()

    /** Every page of the bzip2 dump, its blocks decoded on four workers. */
    @Benchmark public fun bzip2FourWorkers(): Int = runBlocking { scanned(bzip2, workers = 4) }
}

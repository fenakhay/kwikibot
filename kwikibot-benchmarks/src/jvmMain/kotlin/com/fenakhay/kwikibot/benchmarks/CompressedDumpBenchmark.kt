package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.XmlDump
import java.io.File
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream

/** What reading [DumpBenchmark]'s dump costs compressed as gzip and as bzip2, on one thread and on four. */
@OptIn(ExperimentalAtomicApi::class)
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
public class CompressedDumpBenchmark {

    private lateinit var gzip: Path
    private lateinit var bzip2: Path

    /** Compresses the dump, unless an earlier run already did. */
    @Setup
    public fun write() {
        val plain = File(DumpBenchmark.written("dump-benchmark.xml", revisions = 1).toString())
        gzip = compressed(plain, "dump-benchmark.xml.gz") { GZIPOutputStream(it) }
        bzip2 = compressed(plain, "dump-benchmark.xml.bz2") { BZip2CompressorOutputStream(it) }
    }

    /** Every page of the gzip dump, on the calling thread. */
    @Benchmark public fun gzipPages(): Int = XmlDump.pages(gzip).count()

    /** Every page of the bzip2 dump, on the calling thread. */
    @Benchmark public fun bzip2Pages(): Int = XmlDump.pages(bzip2).count()

    /** Every page of the bzip2 dump, its blocks decoded on four workers. */
    @Benchmark
    public fun bzip2FourWorkers(): Int = runBlocking {
        val seen = AtomicInt(0)
        XmlDump.scan(bzip2, workers = 4) {
            val _ = seen.fetchAndIncrement()
        }
        seen.load()
    }

    internal fun compressed(
        plain: File,
        name: String,
        wrap: (java.io.OutputStream) -> java.io.OutputStream,
    ): Path {
        val file = File(CORPUS_DIRECTORY, name)
        if (!file.exists()) {
            val partial = File(CORPUS_DIRECTORY, "$name.${System.nanoTime()}.partial")
            wrap(partial.outputStream().buffered()).use { out -> plain.inputStream().use { it.copyTo(out) } }
            check(partial.renameTo(file)) { "failed to write $file" }
        }
        return Path(file.path)
    }
}

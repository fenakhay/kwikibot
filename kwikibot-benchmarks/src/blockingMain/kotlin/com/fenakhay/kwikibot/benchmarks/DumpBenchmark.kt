package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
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
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path

/**
 * What reading an XML dump costs, over the dumps [DumpFiles] writes.
 *
 * One operation reads the whole dump and does nothing with each page, so the figure is the reader's alone.
 * The history dump gives each page [DumpFiles.REVISIONS] revisions, to time reading every one of them, and
 * the full dump gives each revision every field a real dump has. Compressed dumps are timed by
 * [CompressedDumpBenchmark]. JavaScript has a twin of this suite, which waits on its coroutines instead of
 * blocking.
 */
@OptIn(ExperimentalAtomicApi::class)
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

    /** Every page as its first revision, the default before the latest was, to compare [pages] with. */
    @Benchmark
    public fun pagesFirstRevision(): Int = XmlDump.pages(dump, revisions = DumpRevisions.FIRST).count()

    /** Every page handed to one worker, which should cost what [pages] does. */
    @Benchmark public fun scanOneWorker(): Int = scannedBlocking(dump, workers = 1)

    /** Every page in order from one worker. */
    @Benchmark public fun flowOneWorker(): Int = runBlocking { XmlDump.flow(dump, workers = 1).count() }

    /** Every page handed to four workers. */
    @Benchmark public fun scanFourWorkers(): Int = scannedBlocking(dump, workers = 4)

    /** The latest revision of each page of a history dump. */
    @Benchmark public fun historyLatest(): Int = XmlDump.pages(history).count()

    /** Every revision of each page of a history dump. */
    @Benchmark public fun historyAll(): Int = XmlDump.pages(history, revisions = DumpRevisions.ALL).count()

    /** Every page of the full dump, on the calling thread. */
    @Benchmark public fun fullPages(): Int = XmlDump.pages(full).count()

    /** Every page of the full dump handed to four workers. */
    @Benchmark public fun fullScanFourWorkers(): Int = scannedBlocking(full, workers = 4)
}

/** [scanned], waited for on the calling thread. */
internal fun scannedBlocking(path: Path, workers: Int): Int = runBlocking { scanned(path, workers) }

/** How many pages of [path] [XmlDump.scan] hands to [workers] workers. */
@OptIn(ExperimentalAtomicApi::class)
internal suspend fun scanned(path: Path, workers: Int): Int {
    val seen = AtomicInt(0)
    XmlDump.scan(path, workers = workers) {
        val _ = seen.fetchAndIncrement()
    }
    return seen.load()
}

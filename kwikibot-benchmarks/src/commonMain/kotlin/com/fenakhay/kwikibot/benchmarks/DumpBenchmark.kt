package com.fenakhay.kwikibot.benchmarks

import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.random.Random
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
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/**
 * What reading an XML dump costs, over a dump made from the corpus's pages: the corpus [COPIES] times over,
 * about nine thousand pages, written once beside the corpus.
 *
 * One operation reads the whole dump and does nothing with each page, so the figure is the reader's alone.
 * The history dump gives each page [REVISIONS] revisions, to time reading every one of them. Compressed dumps
 * are timed on the JVM, which has compressors to make them, by [CompressedDumpBenchmark].
 */
@OptIn(ExperimentalAtomicApi::class)
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
public class DumpBenchmark {

    private lateinit var dump: Path
    private lateinit var history: Path

    /** Writes the dumps, unless an earlier run already did. */
    @Setup
    public fun write() {
        dump = written("dump-benchmark.xml", revisions = 1)
        history = written("dump-benchmark-history.xml", revisions = REVISIONS)
    }

    /** Every page, on the calling thread. */
    @Benchmark public fun pages(): Int = XmlDump.pages(dump).count()

    /** Every page as its first revision, the default before the latest was, to compare [pages] with. */
    @Benchmark
    public fun pagesFirstRevision(): Int = XmlDump.pages(dump, revisions = DumpRevisions.FIRST).count()

    /** Every page handed to one worker, which should cost what [pages] does. */
    @Benchmark
    public fun scanOneWorker(): Int = runBlocking {
        val seen = AtomicInt(0)
        XmlDump.scan(dump, workers = 1) {
            val _ = seen.fetchAndIncrement()
        }
        seen.load()
    }

    /** Every page in order from one worker. */
    @Benchmark public fun flowOneWorker(): Int = runBlocking { XmlDump.flow(dump, workers = 1).count() }

    /** Every page handed to four workers. */
    @Benchmark
    public fun scanFourWorkers(): Int = runBlocking {
        val seen = AtomicInt(0)
        XmlDump.scan(dump, workers = 4) {
            val _ = seen.fetchAndIncrement()
        }
        seen.load()
    }

    /** The latest revision of each page of a history dump. */
    @Benchmark public fun historyLatest(): Int = XmlDump.pages(history).count()

    /** Every revision of each page of a history dump. */
    @Benchmark public fun historyAll(): Int = XmlDump.pages(history, revisions = DumpRevisions.ALL).count()

    internal companion object {
        /** How many times the corpus is repeated. */
        const val COPIES = 40

        /** How many revisions each page of the history dump has. */
        const val REVISIONS = 5

        /**
         * The dump at [name] beside the corpus, with each page given [revisions] revisions, written once.
         * Each writer writes a file of its own and moves it into place whole, so two at once cannot mix their
         * bytes.
         */
        fun written(name: String, revisions: Int): Path {
            val path = Path(CORPUS_DIRECTORY, name)
            if (SystemFileSystem.exists(path)) return path
            val partial = Path(CORPUS_DIRECTORY, "$name.${Random.nextLong().toULong()}.partial")
            SystemFileSystem.sink(partial).buffered().use { out ->
                out.writeString(
                    "<mediawiki version=\"0.11\">\n<siteinfo><sitename>Benchmark</sitename></siteinfo>\n"
                )
                var id = 0
                repeat(COPIES) {
                    for (text in Corpus.pages) {
                        id++
                        out.writeString("<page><title>Page $id</title><ns>0</ns><id>$id</id>\n")
                        repeat(revisions) { revision ->
                            out.writeString("<revision><id>${id * revisions + revision}</id><text>")
                            out.writeString(escaped(text))
                            out.writeString("</text></revision>\n")
                        }
                        out.writeString("</page>\n")
                    }
                }
                out.writeString("</mediawiki>\n")
            }
            SystemFileSystem.atomicMove(partial, path)
            return path
        }

        private fun escaped(text: String): String =
            text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}

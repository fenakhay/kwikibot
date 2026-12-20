package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path

/** Reading a release on disk: its pages in order, by lookup, and what it says when it is not all there. */
class CachedDumpTest {

    private val server = DumpServer()
    private val date = LocalDate(2026, 11, 1)

    private fun release(
        set: DumpSet,
        files: List<Pair<String, ByteArray?>>,
        directory: Path = temporaryDirectory("release"),
    ): CachedDump {
        files.forEach { [name, body] -> if (body != null) server.write(Path(directory, name), body) }
        return CachedDump(
            "w",
            set,
            date,
            directory,
            false,
            files.map { DumpFile(it.first, null, "0".repeat(64)) },
        )
    }

    @Test
    fun `a scan reads every page of every file in order and refuses a release that is not all there`() =
        runTest {
            val whole =
                release(
                    DumpSet.Export.CURRENT,
                    listOf(
                        "w-p1p1.xml" to server.dump(1, "Volcano", "lava"),
                        "w-p2p2.xml" to server.dump(2, "Ash", "dust"),
                    ),
                )
            val lock = Mutex()
            val titles = mutableListOf<String>()

            whole.scan { lock.withLock { titles += it.title } }

            titles.sorted() shouldBe listOf("Ash", "Volcano")
            val partial = release(DumpSet.Export.CURRENT, listOf("w-p1p1.xml" to null))
            shouldThrow<IllegalStateException> { partial.scan {} }
            partial.size shouldBe 0
        }

    @Test
    fun `split histories are told apart by their page and a number past any page is no page`() = runTest {
        val dump =
            release(
                DumpSet.Export.HISTORY,
                listOf(
                    "w-p1r1r1.xml" to server.dump(1, "A", "a1"),
                    "w-p1r2r2.xml" to server.dump(1, "A", "a2"),
                    "w-p2r3r3.xml" to server.dump(2, "B", "b1"),
                    "w-p2r4r4.xml" to server.dump(2, "B", "b2"),
                    "w-p99999999999999999999r5r5.xml" to server.dump(3, "C", "c"),
                ),
            )

        dump.flow(revisions = DumpRevisions.LATEST).toList().map { it.text } shouldBe listOf("a2", "b2", "c")
        dump.flow(revisions = DumpRevisions.FIRST).toList().map { it.text } shouldBe listOf("a1", "b1", "c")
    }

    @Test
    fun `only a multistream dump of one file with its index is looked up`() = runTest {
        val index = "w-20261101-pages-articles-multistream-index.txt.bz2"
        val unindexed = release(DumpSet.Legacy.MULTISTREAM, listOf("w-20261101-multistream.xml.bz2" to null))
        val split =
            release(
                DumpSet.Legacy.MULTISTREAM,
                listOf(
                    "w-p1p1-multistream.xml.bz2" to null,
                    "w-p2p2-multistream.xml.bz2" to null,
                    index to null,
                ),
            )

        for (dump in listOf(unindexed, split)) {
            shouldThrow<UnsupportedOperationException> { dump.lookup(pageIds = listOf(1)) }
        }
    }

    @Test
    fun `a release of nothing but an index says nothing of its wiki`() {
        release(
                DumpSet.Legacy.MULTISTREAM,
                listOf("w-pages-articles-multistream-index.txt.bz2" to ByteArray(0)),
            )
            .siteInfo()
            .shouldBeNull()
    }
}

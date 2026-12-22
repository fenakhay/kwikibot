package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

class BatchesTest {

    /**
     * A dump of several megabytes, so that its pages fill many batches and the splitter moves through many
     * arrays: most pages short, some longer than a batch and one longer than a piece, with entities to
     * resolve in place, some pages of two revisions, and some in another namespace.
     */
    private fun dump(): Path {
        val random = Random(20261215)
        val path = Path(temporaryDirectory("kwikibot-batches"), "batches.xml")
        SystemFileSystem.sink(path).buffered().use { out ->
            out.writeString("<mediawiki><siteinfo><sitename>B</sitename></siteinfo>\n")
            for (id in 1..PAGES) {
                val length =
                    when {
                        id == PAGES / 2 -> PIECE + 12_345
                        id % 97 == 0 -> BATCH_BYTES + random.nextInt(BATCH_BYTES)
                        else -> random.nextInt(50, 4_000)
                    }
                out.writeString(
                    "<page><title>Page $id</title><ns>${if (id % 7 == 0) 1 else 0}</ns><id>$id</id>\n"
                )
                repeat(if (id % 5 == 0) 2 else 1) { revision ->
                    out.writeString("<revision><id>${id * 10 + revision}</id>")
                    out.writeString("<timestamp>2026-12-15T20:00:0${revision}Z</timestamp><text>")
                    out.writeString(text(random, length, id, revision))
                    out.writeString("</text></revision>\n")
                }
                out.writeString("</page>\n")
            }
            out.writeString("</mediawiki>\n")
        }
        return path
    }

    private fun text(random: Random, length: Int, id: Int, revision: Int): String = buildString {
        append("r$revision p$id ")
        while (this.length < length) {
            when (random.nextInt(8)) {
                0 -> append("&lt;ref&gt;")
                1 -> append("&quot;é&quot; ")
                2 -> append("&amp;nbsp; 日本 ")
                else -> append("word ")
            }
        }
    }

    private fun DumpPage.key(): String = "$pageId/$revisionId/${text.length}/${text.hashCode()}/$timestamp"

    @Test
    fun `pages read on workers are the pages read in turn in every revision mode`() =
        runTest(timeout = 5.minutes) {
            if (runCatching { temporaryDirectory("kwikibot-batches") }.isFailure) return@runTest
            val path = dump()
            for (revisions in DumpRevisions.entries) {
                for (namespaces in listOf(emptySet(), setOf(1))) {
                    val expected = XmlDump.pages(path, namespaces, revisions).map { it.key() }.toList()
                    for (workers in listOf(1, 3, 8)) {
                        XmlDump.flow(path, namespaces, workers, revisions).toList().map { it.key() } shouldBe
                            expected
                        val lock = Mutex()
                        val seen = mutableListOf<String>()
                        XmlDump.scan(path, namespaces, workers, revisions) {
                            lock.withLock { seen += it.key() }
                        }
                        seen.sorted() shouldBe expected.sorted()
                    }
                }
            }
        }

    @Test
    fun `a batch its receiver refuses ends the cutting with the receiver's failure`() = runTest {
        val page = "<page><title>A</title><revision><text>${"x".repeat(BATCH_BYTES)}</text></revision></page>"
        val xml = "<mediawiki>$page$page</mediawiki>".encodeToByteArray()
        val pieces: Pieces = { piece -> piece(xml, xml.size) }

        assertFailsWith<IllegalStateException> {
                batchesOf(pieces.splitting(), DumpRevisions.LATEST, emptySet(), pooled = 1) {
                    error("refused")
                }
            }
            .message shouldBe "refused"
    }

    private companion object {
        const val PAGES = 3_000
    }
}

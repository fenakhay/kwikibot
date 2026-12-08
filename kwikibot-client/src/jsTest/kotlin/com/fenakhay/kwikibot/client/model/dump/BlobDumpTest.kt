package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.internal.WorkerJobs
import com.fenakhay.kwikibot.client.model.Compression
import com.fenakhay.kwikibot.client.model.DumpFixtures
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.client.model.XmlDump
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.write
import org.w3c.files.Blob

/** Dumps read from a `Blob`, as a browser holds a file, on this thread and on workers. */
class BlobDumpTest {

    @Suppress("UNUSED_PARAMETER", "UnusedParameter")
    private fun blob(bytes: ByteArray): Blob = js("new Blob([bytes])").unsafeCast<Blob>()

    private fun hasBlob(): Boolean = js("typeof Blob !== 'undefined'") as Boolean

    private fun expected(compression: Compression, bytes: ByteArray) =
        XmlDump.pages(Buffer().apply { write(bytes) }, compression = compression).map { it.title }.toList()

    /**
     * A Web Worker that answers in this thread, a turn of the event loop later, as `kwikibot/worker.mjs`
     * would, and that also sends a message of its own, which is not kwikibot's and must be passed over.
     */
    private fun inlineWorker(): dynamic {
        val worker: dynamic = js("({ listeners: [] })")
        worker.addEventListener = { type: String, listener: dynamic ->
            if (type == "message") worker.listeners.push(listener)
        }
        worker.terminate = { worker.terminated = true }
        worker.postMessage = { message: dynamic, _: dynamic ->
            val deliver = { data: dynamic ->
                val event: dynamic = js("({})")
                event.data = data
                (worker.listeners.unsafeCast<Array<dynamic>>()).forEach { listener -> listener(event) }
            }
            js("setTimeout")(
                {
                    deliver(js("({ unrelated: true })"))
                    deliver(WorkerJobs.answer(message)!!.first)
                },
                0,
            )
        }
        return worker
    }

    @Test
    fun `a blob reads as the same pages as the bytes it holds`() = runTest {
        if (!hasBlob()) return@runTest
        for ([compression, bytes] in
            listOf(
                Compression.NONE to DumpFixtures.xml.encodeToByteArray(),
                Compression.GZIP to DumpFixtures.gzip,
                Compression.GZIP to DumpFixtures.gzipMembers,
                Compression.BZIP2 to DumpFixtures.bzip2,
                Compression.BZIP2 to DumpFixtures.bzip2Streams,
            )) {
            blobFlow(blob(bytes), compression, emptySet(), DumpRevisions.LATEST, 1, null).toList().map {
                it.title
            } shouldBe expected(compression, bytes)
        }
    }

    @Test
    fun `bzip2 blocks decoded on web workers give what one thread gives`() = runTest {
        if (!hasBlob()) return@runTest
        val workers = mutableListOf<dynamic>()
        for (bytes in listOf(DumpFixtures.bzip2Blocks, DumpFixtures.bzip2Streams)) {
            val pages =
                blobFlow(blob(bytes), Compression.BZIP2, emptySet(), DumpRevisions.LATEST, 3) {
                        val worker = inlineWorker()
                        val _ = workers.add(worker)
                        worker
                    }
                    .toList()
            pages.map { it.title } shouldBe expected(Compression.BZIP2, bytes)
        }
        workers.size shouldBe 6
        workers.all { worker -> worker.terminated == true } shouldBe true
    }

    @Test
    fun `gzip decoded on a web worker gives what this thread gives, members and all`() = runTest {
        if (!hasBlob()) return@runTest
        var started = 0
        for (bytes in listOf(DumpFixtures.gzip, DumpFixtures.gzipMembers, DumpFixtures.gzipStored)) {
            val pages =
                blobFlow(blob(bytes), Compression.GZIP, emptySet(), DumpRevisions.LATEST, 4) {
                        started++
                        inlineWorker()
                    }
                    .toList()
            pages.map { it.title } shouldBe expected(Compression.GZIP, bytes)
        }
        started shouldBe 3

        if (js("typeof process !== 'undefined'") as Boolean) {
            val pages = 3_000
            fun words(index: Int) =
                (0 until 40).joinToString(" ") { "w${(index * 7919 + it * 104729) % 100003}" }
            fun page(index: Int) =
                "<page><title>P$index</title><ns>0</ns><id>${index + 1}</id>" +
                    "<revision><id>$index</id><text>${words(index)}</text></revision></page>"
            val xml = "<mediawiki>" + (0 until pages).joinToString("") { page(it) } + "</mediawiki>"
            val zlib = js("process.getBuiltinModule('zlib')")
            val raw = zlib.gzipSync(js("new TextEncoder()").encode(xml))
            val big = js("new Int8Array(raw.buffer, raw.byteOffset, raw.length)").unsafeCast<ByteArray>()
            blobFlow(blob(big), Compression.GZIP, emptySet(), DumpRevisions.LATEST, 1) { inlineWorker() }
                .toList()
                .size shouldBe pages
        }

        val cut = DumpFixtures.gzip.copyOf(DumpFixtures.gzip.size - 3)
        assertFailsWith<DumpFormatException> {
                blobFlow(blob(cut), Compression.GZIP, emptySet(), DumpRevisions.LATEST, 1) { inlineWorker() }
                    .toList()
            }
            .code shouldBe DumpFormatException.Code.UNEXPECTED_EOF
    }

    @Test
    fun `a damaged blob gives the pages before the damage and then says so`() = runTest {
        if (!hasBlob()) return@runTest
        val cut = DumpFixtures.bzip2Streams.copyOf(DumpFixtures.bzip2Streams.size - 40)
        val seen = mutableListOf<String>()
        assertFailsWith<DumpFormatException> {
            blobFlow(blob(cut), Compression.BZIP2, emptySet(), DumpRevisions.LATEST, 2) { inlineWorker() }
                .collect { seen += it.title }
        }
        seen shouldBe listOf("Volcano", "Talk:Volcano")

        assertFailsWith<DumpFormatException> {
            blobFlow(
                    blob(DumpFixtures.gzip.copyOf(60)),
                    Compression.GZIP,
                    emptySet(),
                    DumpRevisions.LATEST,
                    1,
                    null,
                )
                .toList()
        }
    }

    @Test
    fun `a blob's siteinfo and the pages its multistream index points to are read`() = runTest {
        if (!hasBlob()) return@runTest
        blobSiteInfo(blob(DumpFixtures.bzip2), Compression.BZIP2)?.siteName shouldBe "Test"
        blobSiteInfo(blob(DumpFixtures.multistream), Compression.BZIP2)?.namespaces?.map { it.name } shouldBe
            listOf("", "Talk")

        val dump = blob(DumpFixtures.multistream)
        val index = blob(DumpFixtures.multistreamIndexBzip2)
        blobLookup(dump, index, Compression.BZIP2, listOf("zed", "talk:a_b"), emptyList(), 2) {
                inlineWorker()
            }
            .toList()
            .map { it.title } shouldBe listOf("Talk:A b", "Zed")
        blobLookup(dump, index, Compression.BZIP2, emptyList(), listOf(4L), 1, null)
            .toList()
            .single()
            .title shouldBe "Lava"
    }
}

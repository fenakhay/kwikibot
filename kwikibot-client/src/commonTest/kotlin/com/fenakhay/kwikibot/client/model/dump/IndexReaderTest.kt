package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpNamespace
import com.fenakhay.kwikibot.client.model.DumpSiteInfo
import com.fenakhay.kwikibot.model.title.TitleCase
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Reading a multistream dump's index, however it arrives and however it is written. */
class IndexReaderTest {

    private fun read(
        index: String,
        pieceSize: Int = index.length,
        titles: Set<String> = emptySet(),
        ids: Set<Long> = emptySet(),
        size: Long = 1_000,
    ): StreamMatches {
        val reader = IndexReader(titles, ids, size)
        index.encodeToByteArray().toList().chunked(pieceSize).forEach { piece ->
            reader.feed(piece.toByteArray(), piece.size)
        }
        return reader.finish()
    }

    @Test
    fun `an index read in pieces of any size with any line ends finds the same streams`() {
        val index = "100:1:Lava\r\n\n\r\n100:2:Lava flow\n250:3:Talk:Lava\r\n400:4:Zed"

        for (size in 1..index.length) {
            val matches = read(index, size, titles = setOf("Lava flow"), ids = setOf(4))
            matches.starts.toList() shouldBe listOf(100L, 400L)
            matches.ends.toList() shouldBe listOf(250L, 1_000L)
            matches.pageIds shouldBe setOf(2L, 4L)
        }
    }

    @Test
    fun `a line longer than any title is refused`() {
        val index = "1:1:" + "x".repeat(70_000) + "\n"

        assertFailsWith<DumpFormatException> { read(index, pieceSize = 1_000) }.message shouldBe
            "a line of the multistream index is longer than any title"
    }

    @Test
    fun `a line whose offset or id is not a number of digits is refused`() {
        for (line in listOf(":1:A", "1:", "1234567890123456789:1:A", "12a:1:A", "1-2:1:A", "5")) {
            assertFailsWith<DumpFormatException> { read("$line\n") }.message shouldBe
                "a line of the multistream index is not offset:id:title"
        }
    }

    @Test
    fun `a stream the index makes longer than any stream can be is refused`() {
        val far = 300_000_000L

        assertFailsWith<DumpFormatException> { read("0:1:A\n$far:2:B\n", ids = setOf(1), size = far * 2) }
        assertFailsWith<DumpFormatException> { read("0:1:A\n", ids = setOf(1), size = far) }.message shouldBe
            "the multistream index names a stream from 0 to $far, longer than any stream can be"
    }

    @Test
    fun `titles are written as the index writes them and one that cannot be is left out`() {
        indexTitles(listOf("lava_flow", " _ ", "Talk:Lava"), siteInfo = null) shouldBe
            setOf("lava flow", "Talk:Lava")

        val siteInfo =
            DumpSiteInfo(
                siteName = null,
                dbName = null,
                base = null,
                generator = null,
                case = TitleCase.FIRST_LETTER,
                namespaces = listOf(DumpNamespace(0, null, ""), DumpNamespace(1, null, "Talk")),
                schemaVersion = null,
                language = null,
            )
        indexTitles(listOf("talk:lava_flow#Section", "La[va", "lava"), siteInfo) shouldBe
            setOf("Talk:Lava flow", "Lava")
    }
}

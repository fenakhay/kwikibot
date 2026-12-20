package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpRevisions
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Where the splitter cuts pages out of XML that arrives oddly, and what it passes over. */
class PageSplitterTest {

    private fun split(
        xml: String,
        splitter: PageSplitter = PageSplitter(),
        pieceSize: Int = Int.MAX_VALUE,
    ): List<String> {
        val pages = mutableListOf<String>()
        xml.encodeToByteArray().toList().chunked(minOf(pieceSize, xml.length.coerceAtLeast(1))).forEach {
            piece ->
            val bytes = piece.toByteArray()
            splitter.feed(bytes, bytes.size) { pages += it.decodeToString() }
        }
        splitter.finish()
        return pages
    }

    @Test
    fun `a run of pages cut from a dump may end without the dump's closing tag and a dump may not`() {
        val run = "<page><title>A</title></page><page><title>B</title></page>"

        split(run, PageSplitter(fragment = true)).size shouldBe 2
        assertFailsWith<DumpFormatException> { split("<mediawiki>$run") }.code shouldBe
            DumpFormatException.Code.UNEXPECTED_EOF
    }

    @Test
    fun `a page names its namespace or is in the main one when the splitter passes pages over`() {
        val xml =
            "<mediawiki><page><title>A</title><revision><id>1</id></revision></page>" +
                "<page><title>B</title><ns>talk</ns><revision><id>2</id></revision></page>" +
                "<page><title>C</title><ns>1</ns><revision><id>3</id></revision></page></mediawiki>"

        for (revisions in listOf(DumpRevisions.LATEST, DumpRevisions.ALL)) {
            val main = split(xml, PageSplitter(revisions = revisions, namespaces = setOf(0)))
            main.map { it.substringAfter("<title>").first() } shouldBe listOf('A', 'B')
            split(xml, PageSplitter(revisions = revisions, namespaces = setOf(1))).single() shouldBe
                "<page><title>C</title><ns>1</ns><revision><id>3</id></revision>"
        }
    }

    @Test
    fun `a page whose namespace is not closed before its revision is not passed over`() {
        val xml = "<mediawiki><page><title>A</title><ns>1<revision><id>1</id></revision></page></mediawiki>"

        split(xml, PageSplitter(revisions = DumpRevisions.LATEST, namespaces = setOf(0))).size shouldBe 1
    }

    @Test
    fun `a page passed over is passed over whatever pieces its closing tag arrives in`() {
        val xml =
            "<mediawiki><page><title>A</title><ns>0</ns><revision><id>1</id></revision><revision><id>2</id>" +
                "</revision></page><page><title>B</title><ns>1</ns><revision><id>3</id></revision></page>" +
                "</mediawiki>"

        for (size in 1..12) {
            val splitter = PageSplitter(revisions = DumpRevisions.LATEST, namespaces = setOf(1))
            split(xml, splitter, size).single().substringAfter("<title>").first() shouldBe 'B'
        }
    }

    @Test
    fun `a page tag may end its name with a tab or a carriage return or close itself at once`() {
        val xml = "<mediawiki><page\t><title>A</title></page\r><page\r\n></page><page/></mediawiki>"

        split(xml).map { it.substringAfter("<title>", "").substringBefore('<') } shouldBe listOf("A", "", "")
    }

    @Test
    fun `a tag whose name only starts with page or revision is not taken for one`() {
        val xml =
            "<mediawiki><page><title>A</title><pages>x</pages><revision><id>1</id><revisions/></revision>" +
                "</page></mediawiki>"

        for (revisions in DumpRevisions.entries) split(xml, PageSplitter(revisions = revisions)).size shouldBe
            1
    }

    @Test
    fun `a dump that starts with either byte order mark of UTF-16 is refused`() {
        for (mark in
            listOf(byteArrayOf(0xFE.toByte(), 0xFF.toByte()), byteArrayOf(0xFF.toByte(), 0xFE.toByte()))) {
            val bytes = mark + ByteArray(20)
            assertFailsWith<DumpFormatException> { PageSplitter().feed(bytes, bytes.size) {} }
                .message shouldBe "this dump is in UTF-16, and only UTF-8 is read"
        }
    }

    @Test
    fun `a declaration that never closes is given up on and the dump is read without it`() {
        val xml =
            "<?xml version=\"1.0\" " +
                " ".repeat(5_000) +
                "<mediawiki><page><title>A</title></page></mediawiki>"

        split(xml, pieceSize = 1_000).single() shouldBe "<page><title>A</title></page>"
    }
}

package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.model.dump.DumpFormatException
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.io.Buffer
import kotlinx.io.write

/** How the fields of a page are read when a dump writes them in ways MediaWiki itself does not. */
class DumpPageFieldsTest {

    private fun pageOf(body: String): DumpPage =
        XmlDump.pages(
                Buffer().apply { write("<mediawiki><page>$body</page></mediawiki>".encodeToByteArray()) }
            )
            .single()

    private fun refused(body: String) = assertFailsWith<DumpFormatException> { pageOf(body) }.code

    @Test
    fun `numbers are read with any blanks around them and fall back to reading the text`() {
        pageOf("<id>\n\t 7 \t\n</id><revision><id> 8</id><parentid>-5</parentid></revision>").let {
            it.pageId shouldBe 7L
            it.revisionId shouldBe 8L
            it.parentId shouldBe -5L
        }
        pageOf("<id>   </id><revision><parentid>1234567890123456789</parentid></revision>").let {
            it.pageId shouldBe 0L
            it.parentId shouldBe 1234567890123456789L
        }
        pageOf("<revision><parentid>99999999999999999999</parentid></revision>").parentId.shouldBeNull()
        pageOf("<revision><parentid>12ab</parentid></revision>").parentId.shouldBeNull()
    }

    @Test
    fun `a namespace too large or too small for a number of its kind is the main namespace`() {
        pageOf("<ns>3000000000</ns>").namespace shouldBe 0
        pageOf("<ns>-3000000000</ns>").namespace shouldBe 0
        pageOf("<ns>-1</ns>").namespace shouldBe -1
    }

    @Test
    fun `elements of every length the reader does not know are passed over`() {
        val unknown =
            listOf("a", "xy", "xs", "foo", "abcd", "abcde", "abcdefgh", "abcdefghij", "abcdefghijkl", "tïtle")
        val body = unknown.joinToString("") { "<$it>x</$it>" } + "<origin/><title>A</title>"

        pageOf(body).title shouldBe "A"
    }

    @Test
    fun `a tag whose name holds a quote hiding a greater-than sign is passed over`() {
        pageOf("<a\">\"/><title>A</title>").title shouldBe "A"
    }

    @Test
    fun `a minor flag written as a pair of tags is a minor flag`() {
        pageOf("<revision><minor></minor><id>2</id></revision>").let {
            it.isMinor shouldBe true
            it.revisionId shouldBe 2L
        }
    }

    @Test
    fun `an element the reader does not know left open to the end of the page is refused as cut`() {
        refused("<title>A</title><abcdefghijkl>x") shouldBe DumpFormatException.Code.UNEXPECTED_EOF
    }

    @Test
    fun `a flag with nothing after its equals sign is not set`() {
        pageOf("<revision><comment deleted=>c</comment></revision>").isCommentDeleted shouldBe false
    }

    @Test
    fun `a value in single quotes is read like one in double quotes`() {
        pageOf("<redirect title='Lava &amp; co'/>").redirectTarget shouldBe "Lava & co"
        pageOf("<redirect title=\"It's\"/>").redirectTarget shouldBe "It's"
    }

    @Test
    fun `an attribute whose value is not in quotes is refused`() {
        for (attributes in listOf("title=Lava", "title=", "a'b title=\"x'")) {
            refused("<redirect $attributes/><title>A</title>") shouldBe DumpFormatException.Code.BAD_DATA
        }
        refused("<redirect title=>") shouldBe DumpFormatException.Code.BAD_DATA
    }

    @Test
    fun `a tab a private use character and a reference to them read as what they name`() {
        pageOf("<title>&#9;&#xE000;</title><revision><text>a&#9;b</text></revision>").let {
            it.title shouldBe "\t\uE000"
            it.text shouldBe "a\tb"
        }
    }

    @Test
    fun `a text with a named entity cut short or misspelt is refused`() {
        for (text in listOf("a&lt", "&quo", "&ltx;", "&apos")) {
            refused("<revision><text>$text</text></revision>") shouldBe DumpFormatException.Code.BAD_DATA
        }
    }

    @Test
    fun `an entity that only starts like one XML names is refused`() {
        for (entity in listOf("abc", "amx", "lx", "gx", "#", "#x")) {
            refused("<title>&$entity;</title>") shouldBe DumpFormatException.Code.BAD_DATA
        }
    }
}

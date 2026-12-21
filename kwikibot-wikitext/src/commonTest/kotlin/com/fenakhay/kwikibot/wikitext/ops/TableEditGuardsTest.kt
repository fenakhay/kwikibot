package com.fenakhay.kwikibot.wikitext.ops

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Comment
import com.fenakhay.kwikibot.wikitext.node.TextNode
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Edits that would leave a table other than the one asked for, each refused rather than written. */
class TableEditGuardsTest {

    private fun table(text: String): Table = Wikitext.parse(text).tables().single()

    private fun refused(edit: () -> Markup): String =
        assertFailsWith<IllegalArgumentException> { edit() }.message.orEmpty()

    private val structure = "the edit would change the table's structure"

    /** Content MediaWiki reads as opening a table, a form feed between its colon and its `{|`. */
    private val opensTable = "x\n:\u000C{|"

    private val unclosed = "an unclosed comment would hide everything after it"

    private val unpaired = "an unpaired {{, }}, [[, ]] or tag would pair with markup outside it"

    @Test
    fun `a cell's attributes that would split the cell in two are refused`() {
        val cell = table("{|\n| a\n|}").rows[0].cells[0]

        refused { cell.withAttributes("x {{!!}} y") } shouldBe structure
        refused { cell.withAttributes("x {{!}} y") } shouldBe structure
    }

    @Test
    fun `content whose start a comment hides so that a row marker follows the cell's pipe is refused`() {
        val cell = table("{|\n|a\n|}").rows[0].cells[0]

        refused { cell.withContent(Markup(listOf(Comment("c"), TextNode("-")))) } shouldBe structure
        refused { cell.withContent("<!--c-->+x") } shouldBe structure
    }

    @Test
    fun `content that opens a table after a form feed is refused as a table it does not close`() {
        val reason = "the content cannot go in this cell: it opens a table it does not close"

        refused { table("{|\n| a\n|}").rows[0].cells[0].withContent(Markup.of(opensTable)) } shouldBe reason
        refused { table("{|\n| a\n|}\n|}").rows[0].cells[0].withContent(Markup.of(opensTable)) } shouldBe
            reason
    }

    @Test
    fun `a table opened after a form feed and closed in the content is its own`() {
        val cell = table("{|\n| a\n|}").rows[0].cells[0]

        cell.withContent(Markup.of("$opensTable\n| n\n|}")).serialize() shouldBe
            "{|\n| x\n:\u000C{|\n| n\n|}\n|}"
    }

    @Test
    fun `a new row that opens a table after a form feed is refused`() {
        val reason = "the cell cannot be written: it opens a table it does not close"

        refused { table("{|\n| a\n|}").withRow(opensTable) } shouldBe reason
        refused { table("{|\n| a\n|+ cap\n|}\n|}").withRow(opensTable) } shouldBe reason
    }

    @Test
    fun `a new row whose first cell opens a comment over the rest of it is refused`() {
        refused { table("{|\n| a").withRow("<!--", "b") } shouldBe "the cell cannot be written: $unclosed"
    }

    @Test
    fun `a comment left open is refused wherever a table edit or a new table would write it`() {
        val one = table("{|\n| a\n|}")
        val two = table("{|\n| a\n|-\n| b\n|}")

        refused { one.withRow("<!--") } shouldBe "the cell cannot be written: $unclosed"
        refused { two.withColumn("<!--", "c") } shouldBe "the cell cannot be written: $unclosed"
        refused { one.withAttributes("x <!--") } shouldBe "the attributes cannot be written: $unclosed"
        refused { one.rows[0].cells[0].withAttributes("x <!--") } shouldBe unclosed
        refused { one.rows[0].cells[0].withContent("<span><!--</span>") } shouldContain unclosed
        assertFailsWith<IllegalArgumentException> { TableBuilder().row("<!--").build() }.message shouldBe
            "the cell cannot be written: $unclosed"
        assertFailsWith<IllegalArgumentException> { TableBuilder().caption("a <!--").build() }
            .message shouldBe "the cell cannot be written: $unclosed"
        assertFailsWith<IllegalArgumentException> { TableBuilder().attributes("<!--") }.message shouldBe
            "the attributes cannot be written: $unclosed"
        assertFailsWith<IllegalArgumentException> { TableBuilder.Cell("a", attributes = "<!--") }
            .message shouldBe "the attributes cannot be a cell's: $unclosed"
    }

    @Test
    fun `content that leaves a template or link unpaired is refused`() {
        val braces = table("{|\n| a\n| b}}\n|}").rows[0].cells[0]
        val brackets = table("{|\n| a\n| b]]\n|}").rows[0].cells[0]
        val opened = table("{|\n| {{a [[b\n| c\n|}").rows[0].cells[1]
        val reason = "the content cannot go in this cell: $unpaired"

        for (content in listOf("{{x", "{{{x", "x <span>{{y</span>", "[https://example.org {{x]")) {
            refused { braces.withContent(content) } shouldBe reason
            refused { braces.withContent(Markup.of(content)) } shouldBe reason
        }
        refused { brackets.withContent("[[x") } shouldBe reason
        refused { opened.withContent("}}") } shouldBe reason
        refused { opened.withContent("x]]") } shouldBe reason
        refused { braces.withContent("{{x [[y]]") } shouldBe reason
        refused { braces.withContent("{{x <!--") } shouldBe "the content cannot go in this cell: $unclosed"
        refused { braces.withContent("==<!--=") } shouldBe "the content cannot go in this cell: $unclosed"
    }

    @Test
    fun `content that leaves an extension or transclusion tag unpaired is refused`() {
        val cell = table("{|\n| a\n| b</nowiki>\n|}").rows[0].cells[0]
        val tags =
            listOf("<nowiki>x", "x</ref>", "<ref", "<REF name=a>x", "<includeonly>x", "x</includeonly>")

        for (content in tags + "== <ref>x ==") {
            refused { cell.withContent(content) } shouldBe "the content cannot go in this cell: $unpaired"
        }
    }

    @Test
    fun `a less-than sign or a tag that pairs or is no extension tag is content like any other`() {
        val cell = table("{|\n| a\n| b</nowiki>\n|}").rows[0].cells[0]
        val content = "a < b <refx> <ref<x <noinclude>y</noinclude> <ref>z</ref> <br> <span>c</span> </ <"

        cell.withContent(content).serialize() shouldBe "{|\n| $content\n| b</nowiki>\n|}"
    }

    @Test
    fun `attributes that leave a template or link unpaired are refused`() {
        val table = table("{|\n| a\n| b}}\n|}")

        refused { table.withAttributes("style={{x") } shouldBe "the attributes cannot be written: $unpaired"
        refused { table.rows[0].withAttributes("x]]") } shouldBe "the attributes cannot be written: $unpaired"
        refused { table.rows[0].cells[0].withAttributes("style={{x") } shouldBe unpaired
        assertFailsWith<IllegalArgumentException> { TableBuilder().attributes("}}") }.message shouldBe
            "the attributes cannot be written: $unpaired"
    }

    @Test
    fun `braces and brackets that pair or sit in an extension tag are content like any other`() {
        val cell = table("{|\n| a\n| b}}\n|}").rows[0].cells[0]
        val content = "{{x}} [[y]] a{b}c [z] <nowiki>{{</nowiki><ref>]]</ref><!-- {{ -->"

        cell.withContent(content).serialize() shouldBe "{|\n| $content\n| b}}\n|}"
        table("{|\n| a\n|}").withAttributes("style={{x}}").serialize() shouldBe "{| style={{x}}\n| a\n|}"
    }

    @Test
    fun `content with more than one thing wrong is refused for the first`() {
        val cell = table("{|\n| a\n|}").rows[0].cells[0]

        refused { cell.withContent(Markup.of("a|b\n|c\n!d")) } shouldContain "a | on its first line"
        refused { cell.withContent(Markup.of("a\n|c\n!d")) } shouldContain "a line starting with |"
        refused { cell.withContent(Markup.of("a|b\n:{|")) } shouldContain "a | on its first line"
    }

    @Test
    fun `two bangs are refused in a header cell's first line and nowhere else`() {
        val header = table("{|\n! a\n|}").rows[0].cells[0]
        val data = table("{|\n| a\n|}").rows[0].cells[0]

        refused { header.withContent(Markup.of("b!!c")) } shouldContain "a !! on its first line"
        header.withContent(Markup.of("b!c! d")).serialize() shouldBe "{|\n! b!c! d\n|}"
        header.withContent(Markup.of("b\nc!!d")).serialize() shouldBe "{|\n! b\nc!!d\n|}"
        data.withContent(Markup.of("b!!c")).serialize() shouldBe "{|\n| b!!c\n|}"
    }

    @Test
    fun `a nested table's own lines are its own whatever they start with`() {
        val cell = table("{|\n| a\n|}").rows[0].cells[0]

        cell.withContent(Markup.of("x\n{|\n|\nx y\n| z\n|}\ny")).serialize() shouldBe
            "{|\n| x\n{|\n|\nx y\n| z\n|}\ny\n|}"
        cell.withContent(Markup.of("x\n: \t{|\n| n\n|}")).serialize() shouldBe "{|\n| x\n: \t{|\n| n\n|}\n|}"
    }

    @Test
    fun `lines of colons or braces that open no table are content like any other`() {
        val cell = table("{|\n| a\n|}").rows[0].cells[0]

        cell.withContent(Markup.of("x\n::\n:\n{x\n{\n:{")).serialize() shouldBe
            "{|\n| x\n::\n:\n{x\n{\n:{\n|}"
    }

    @Test
    fun `a later line of a new cell that starts with a template or a link is left as it is`() {
        TableBuilder().row("a\n{{x}} b", "c\n[[d]]").build() shouldBe
            "{| class=\"wikitable\"\n| a\n{{x}} b\n| c\n[[d]]\n|}"
    }

    @Test
    fun `row attributes that open a comment over the row's first line are refused`() {
        val row = Wikitext.parse("{|\n|").tables().single().rows.single()

        assertFailsWith<IllegalArgumentException> { row.withAttributes("<!--") }.message shouldBe
            "the attributes cannot be written: $unclosed"
    }
}

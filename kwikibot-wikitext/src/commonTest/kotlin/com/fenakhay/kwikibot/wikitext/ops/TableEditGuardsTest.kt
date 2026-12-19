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
    fun `content that opens a table the page then closes for it is refused`() {
        refused { table("{|\n| a\n|}").rows[0].cells[0].withContent(Markup.of(opensTable)) } shouldBe
            structure
        refused { table("{|\n| a\n|}\n|}").rows[0].cells[0].withContent(Markup.of(opensTable)) } shouldBe
            structure
    }

    @Test
    fun `a new row that opens a table taking the rows or the caption after it is refused`() {
        refused { table("{|\n| a\n|}").withRow(opensTable) } shouldBe structure
        refused { table("{|\n| a\n|+ cap\n|}\n|}").withRow(opensTable) } shouldBe structure
    }

    @Test
    fun `a new row whose first cell opens a comment over the rest of it is refused`() {
        refused { table("{|\n| a").withRow("<!--", "b") } shouldBe structure
    }

    @Test
    fun `content with more than one thing wrong is refused for the first`() {
        val cell = table("{|\n| a\n|}").rows[0].cells[0]

        refused { cell.withContent(Markup.of("a|b\n|c\n!d")) } shouldContain "a | on its first line"
        refused { cell.withContent(Markup.of("a\n|c\n!d")) } shouldContain "a line starting with |"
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
            "the edit would change the table's structure"
    }
}

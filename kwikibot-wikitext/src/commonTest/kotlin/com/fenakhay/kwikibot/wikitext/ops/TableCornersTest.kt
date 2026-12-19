package com.fenakhay.kwikibot.wikitext.ops

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Tag
import com.fenakhay.kwikibot.wikitext.node.TextNode
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** The less usual tables: how the odd ones are read, and what the edits make of them. */
class TableCornersTest {

    private fun table(text: String): Table = Wikitext.parse(text).tables().single()

    private fun Table.cells(): List<List<String>> = rows.map { row -> row.cells.map { it.text } }

    @Test
    fun `a table with no rows has no header row and no headers`() {
        val table = table("{|\n|}")

        table.headerRow.shouldBeNull()
        table.headers.shouldBeEmpty()
    }

    @Test
    fun `a header row shorter than the rows under it has an empty header over the rest`() {
        table("{|\n! a\n|-\n| 1 || 2\n|}").headers shouldBe listOf("a", "")
    }

    @Test
    fun `a bang before a dash or a brace starts a header cell and no row or end`() {
        val table = table("{|\n!- a\n!} b\n|}")

        table.cells() shouldBe listOf(listOf("- a", "} b"))
        table.rows.single().isHeader shouldBe true
        table.isClosed shouldBe true
    }

    @Test
    fun `a bracket or a hyphen on its own before a cell's pipe leaves the cell its attributes`() {
        val cells = table("{|\n| [x] | c\n| a-b | d\n| a[ | e\n|}").rows.single().cells

        cells.map { it.attributes } shouldBe listOf("[x]", "a-b", "a[")
        cells.map { it.text } shouldBe listOf("c", "d", "e")
    }

    @Test
    fun `any whitespace may stand between a table's colons and its opening`() {
        for (space in listOf(" ", "\t", "\r", "\u000B", "\u000C")) {
            val table = Wikitext.parse("x\n:$space{|\n| a\n|}").tables().single()

            table.indent shouldBe 1
            table.cells() shouldBe listOf(listOf("a"))
        }
        Wikitext.parse("\u000C{|\n| a\n|}").tables().single().indent shouldBe 0
    }

    @Test
    fun `a table written with carriage returns and other space PHP trims is read the same`() {
        val table = table("{|\r\n| a\r\n|-\r\n\u000B| b \u0000\r\n\t|}\r")

        table.rows.map { row -> row.cells.size } shouldBe listOf(1, 1)
        table.rows[0].cells[0].text shouldBe "a"
        table.isClosed shouldBe true
    }

    @Test
    fun `a tag written as wiki markup is one character to a table unless it is a list marker`() {
        val nodes =
            listOf(
                TextNode("{|\n| a\n"),
                Tag("hr", wikiMarkup = "----", selfClosing = true),
                TextNode("\n| b\n"),
                Tag("x", wikiMarkup = "~", selfClosing = true),
                TextNode(" c\n"),
                Tag("b", Markup.of("z"), wikiMarkup = "'''"),
                TextNode("\n"),
                Tag("li", wikiMarkup = "*", selfClosing = true),
                TextNode(" d\n|}"),
            )

        val cells = Markup(nodes).tables().single().rows.single().cells

        cells.map { it.content.serialize() } shouldBe listOf(" a\n----", " b\n~ c\n'''z'''\n* d")
    }

    @Test
    fun `a row is removed only where there is one`() {
        val table = table("{|\n| a\n|}")

        assertFailsWith<IndexOutOfBoundsException> { table.withoutRow(-1) }.message shouldBe
            "row -1 is outside the 1 rows of the table"
        assertFailsWith<IndexOutOfBoundsException> { table.withoutRow(1) }.message shouldBe
            "row 1 is outside the 1 rows of the table"
    }

    @Test
    fun `a column is not added to a table with a cell spanning columns or rows`() {
        val reason = "a cell spans rows or columns"

        assertFailsWith<IllegalStateException> {
                table("{|\n| colspan=2 | a\n|-\n| b\n|}").withColumn("x", "y")
            }
            .message shouldContain reason
        assertFailsWith<IllegalStateException> {
                table("{|\n| rowspan=2 | a\n|-\n| b\n|}").withColumn("x", "y")
            }
            .message shouldContain reason
    }

    @Test
    fun `a column needs as many cells as the table has rows`() {
        assertFailsWith<IllegalArgumentException> { table("{|\n| a\n|}").withColumn("x", "y") }
            .message shouldBe "a new column needs one cell for each of the 1 rows"
        assertFailsWith<IllegalArgumentException> { table("{|\n| a\n|-\n| b\n|}").withColumn("x") }
            .message shouldBe "a new column needs one cell for each of the 2 rows"
    }

    @Test
    fun `a column added to rows written on one line with no spaces is written the same`() {
        table("{|\n|a||b\n|-\n!c!!d\n|}").withColumn("x", "y").serialize() shouldBe
            "{|\n|a||b||x\n|-\n!c!!d!!y\n|}"
        table("{|\n| a || b\n|}").withColumn("x").serialize() shouldBe "{|\n| a || b || x\n|}"
    }

    @Test
    fun `an empty cell in a new row of a table written without spaces is a bare marker`() {
        table("{|\n|a\n|}").withRow("", "-").serialize() shouldBe "{|\n|a\n|-\n|\n| -\n|}"
        table("{|\n| a\n|}").withRow("").serialize() shouldBe "{|\n| a\n|-\n|\n|}"
    }

    @Test
    fun `a cell's new attributes keep a space before its pipe whether it had one or not`() {
        table("{|\n| style=x | a\n|}").rows[0].cells[0].withAttributes("id=y").serialize() shouldBe
            "{|\n| id=y | a\n|}"
        table("{|\n|style=x|a\n|}").rows[0].cells[0].withAttributes("id=y").serialize() shouldBe
            "{|\n| id=y |a\n|}"
    }

    @Test
    fun `a table nothing closes is edited as one nothing closes`() {
        val table = table("{|\n| a")

        table.rows[0].cells[0].withContent("b").serialize() shouldBe "{|\n| b"
        table.withRow("c").serialize() shouldBe "{|\n| a\n|-\n| c"
    }

    @Test
    fun `a table after another or nested after a caption's own is the one its edit changes`() {
        Wikitext.parse("{|\n| a\n|}\n{|\n| b\n|}")
            .tables()[1]
            .rows[0]
            .cells[0]
            .withContent("z")
            .serialize() shouldBe "{|\n| a\n|}\n{|\n| z\n|}"

        val outer = table("{|\n| a\n{|\n| n1\n|}\n|+ cap\n{|\n| n2\n|}\n|}")
        val inCell = outer.rows[0].cells[0].tables().single()
        val inCaption = outer.caption!!.tables().single()

        inCell.rows[0].cells[0].withContent("z").serialize() shouldBe
            "{|\n| a\n{|\n| z\n|}\n|+ cap\n{|\n| n2\n|}\n|}"
        inCaption.rows[0].cells[0].withContent("z").serialize() shouldBe
            "{|\n| a\n{|\n| n1\n|}\n|+ cap\n{|\n| z\n|}\n|}"
    }

    @Test
    fun `a span is read from the digits after any space and plus sign and nothing past them`() {
        listOf(" +3x", "3 ", "007", "3.5").map { Table.span(it, 1000, zero = 1) } shouldBe listOf(3, 3, 7, 3)
        listOf("+", "x", "", "-2", null).map { Table.span(it, 1000, zero = 1) } shouldBe listOf(1, 1, 1, 1, 1)
        Table.span("0", 1000, zero = 0) shouldBe 0
        Table.span("99999999", 1000, zero = 1) shouldBe 1000
        Table.span("1001", 1000, zero = 1) shouldBe 1000
    }
}

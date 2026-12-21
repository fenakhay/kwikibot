package com.fenakhay.kwikibot.wikitext.ops

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test

/**
 * Random edits to random tables, each one accepted read back from the page it writes.
 *
 * A table edit returns the page as spliced nodes, and what a bot saves is that page written out. Here a page
 * around a table holds the markup that pairs across lines, braces, brackets, comments, inline and extension
 * tags, in its cells and around the table; a random edit puts more of it in. Every edit that is not refused
 * must write a page whose table, parsed again, has the rows, cells, caption and `|}` the edit means, and
 * reads as the returned nodes read it. Seeded, so a failure reproduces.
 */
class TableEditFuzzTest {

    private val pieces =
        listOf(
            "a",
            "b",
            " ",
            "\n",
            "|",
            "!",
            "||",
            "!!",
            "{{",
            "}}",
            "[[",
            "]]",
            "{",
            "}",
            "[",
            "]",
            "<!--",
            "-->",
            "{|",
            "|}",
            "|-",
            "|+",
            ":",
            "\u000C",
            "-",
            "+",
            "=",
            "''",
            "{{!}}",
            "{{x}}",
            "[[y]]",
            "[[y|z]]",
            "<span>",
            "</span>",
            "<b>",
            "</b>",
            "<nowiki>",
            "</nowiki>",
            "<ref>",
            "</ref>",
            "<!--</nowiki>-->",
            "<includeonly>",
            "</includeonly>",
        )

    private val cells =
        listOf(
            "a",
            "b}}",
            "{{c",
            "d]]",
            "[[e",
            "h -->",
            "<span>i",
            "j</span>",
            "<nowiki>g",
            "f</nowiki>",
            "<!--k-->",
            "{{l}}",
            "m\nn",
            "o\n{|\n| p\n|-\n! q\n|}",
            "<div>\n{|\n| r\n|}</div>",
        )

    private val before = listOf("", "x\n", "{{p\n", "[[p\n", "<!-- \n", "<span>\n", "<nowiki>\n", "<div>\n")

    private val after = listOf("", "\n}}", "\ny]]", "\n-->", "\n</span>", "\n</nowiki>", "\n</div>", "\nz")

    @Test
    fun `every table edit that is accepted writes a page that reads back as the edit means`() {
        val random = Random(SEED)
        val failures = ArrayList<String>()
        var accepted = 0

        repeat(CASES) {
            val page = page(random)
            val tables = everyTable(Wikitext.parse(page))
            if (tables.isEmpty()) return@repeat
            val table = tables.random(random)
            val content = buildString {
                repeat(random.nextInt(MAX_PIECES + 1)) { append(pieces.random(random)) }
            }
            val op = random.nextInt(OPS)
            val [result, expected] =
                try {
                    edit(table, op, content, random) ?: return@repeat
                } catch (_: IllegalArgumentException) {
                    return@repeat
                } catch (_: IllegalStateException) {
                    return@repeat
                }
            accepted++
            val start = table.pageRange.first
            val written = result.serialize()
            val returned = everyTable(result).firstOrNull { it.pageRange.first == start }?.let(::outline)
            val reread = everyTable(Wikitext.parse(written)).firstOrNull { it.pageRange.first == start }
            val problem =
                when {
                    reread == null -> "no table reads back"
                    shape(reread) != expected -> "reads back as ${shape(reread)}, not $expected"
                    outline(reread) != returned -> "reads back as ${outline(reread)}, not $returned"
                    else -> null
                }
            if (problem != null && failures.size < SHOWN) {
                failures +=
                    "op $op with ${content.escaped()} on ${page.escaped()}\n" +
                        "wrote ${written.escaped()}: $problem"
            }
        }

        failures.joinToString("\n\n") shouldBe ""
        (accepted > CASES / 4) shouldBe true
    }

    private fun page(random: Random): String = buildString {
        append(before.random(random))
        append("{|")
        if (random.nextInt(4) == 0) append(" class=x")
        if (random.nextInt(3) == 0) append("\n|+ ").append(cells.random(random))
        val rows = 1 + random.nextInt(3)
        val width = 1 + random.nextInt(3)
        val inline = random.nextBoolean()
        repeat(rows) { row ->
            if (row > 0 || random.nextBoolean()) append("\n|-")
            val marker = if (random.nextInt(4) == 0) "!" else "|"
            repeat(width) { column ->
                append(if (column > 0 && inline) " $marker$marker " else "\n$marker ")
                append(cells.random(random))
            }
        }
        if (random.nextInt(6) > 0) append("\n|}")
        append(after.random(random))
    }

    /**
     * [op] made on [table] with [content], and the shape the table should then have, or `null` to skip it.
     */
    private fun edit(table: Table, op: Int, content: String, random: Random): Pair<Markup, String>? =
        if (op < ROW_OPS) rowEdit(table, op, content, random) else sameShape(table, op, content, random)

    /** An edit that adds or takes out a row or a column. */
    private fun rowEdit(table: Table, op: Int, content: String, random: Random): Pair<Markup, String>? {
        val shape = shape(table)
        val rows = table.rows
        return when (op) {
            0 -> table.withRow(content, "z") to withRow(shape, rows.size, "dd")
            1 -> {
                val index = random.nextInt(rows.size + 1)
                table.withRowAt(index, listOf(TableBuilder.Cell(content, isHeader = true))) to
                    withRow(shape, index, "h")
            }
            2 -> {
                if (rows.isEmpty()) return null
                val index = random.nextInt(rows.size)
                table.withoutRow(index) to rowsOf(shape) { it.apply { removeAt(index) } }
            }
            else ->
                table.withColumn(*Array(rows.size) { content }) to
                    rowsOf(shape) { kinds ->
                        kinds.mapIndexedTo(ArrayList()) { index, row ->
                            row + if (rows[index].cells.last().isHeader) "h" else "d"
                        }
                    }
        }
    }

    /** An edit that leaves the rows and cells as they are. */
    private fun sameShape(table: Table, op: Int, content: String, random: Random): Pair<Markup, String>? {
        val cell = table.rows.flatMap { it.cells }.randomOrNull(random)
        val edited =
            when (op) {
                ROW_OPS -> cell?.withContent(content)
                ROW_OPS + 1 -> cell?.withContent(Wikitext.parse(content))
                ROW_OPS + 2 -> table.caption?.withContent(content)
                ROW_OPS + 3 -> table.withAttributes(content)
                ROW_OPS + 4 -> table.rows.randomOrNull(random)?.withAttributes(content)
                else -> cell?.withAttributes(content)
            }
        return edited?.let { it to shape(table) }
    }

    private fun withRow(shape: String, index: Int, kinds: String): String =
        rowsOf(shape) { it.apply { add(index, kinds) } }

    private fun rowsOf(shape: String, change: (ArrayList<String>) -> List<String>): String {
        val [head, rows] = shape.split("#", limit = 2)
        val kinds = if (rows.isEmpty()) ArrayList() else rows.split("/").toCollection(ArrayList())
        return head + "#" + change(kinds).joinToString("/")
    }

    private fun shape(table: Table): String =
        (if (table.isClosed) "c" else "o") +
            (if (table.caption != null) "+" else "") +
            "#" +
            table.rows.joinToString("/") { row ->
                row.cells.joinToString("") { if (it.isHeader) "h" else "d" }
            }

    private fun outline(table: Table): String = buildString {
        append(shape(table)).append(" [").append(table.attributes).append(']')
        table.caption?.let { append(" +").append(it.content.serialize().escaped()) }
        for (row in table.rows) {
            append(" -[").append(row.attributes).append(']')
            for (cell in row.cells) {
                append(if (cell.isHeader) " ! [" else " | [").append(cell.attributes).append("] ")
                append(cell.content.serialize().escaped())
            }
        }
    }

    private fun everyTable(markup: Markup): List<Table> = markup.tables().flatMap(::withNested)

    private fun withNested(table: Table): List<Table> =
        listOf(table) +
            (listOfNotNull(table.caption) + table.rows.flatMap { it.cells }).flatMap { cell ->
                cell.tables().flatMap(::withNested)
            }

    private fun String.escaped(): String = replace("\n", "\\n").replace("\u000C", "\\f")

    private companion object {
        const val SEED = 20_261_114
        const val CASES = 10_000
        const val MAX_PIECES = 5
        const val OPS = 10
        const val ROW_OPS = 4
        const val SHOWN = 15
    }
}

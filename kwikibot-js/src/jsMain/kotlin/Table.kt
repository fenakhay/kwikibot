import com.fenakhay.kwikibot.wikitext.ops.Table as ParsedTable

/**
 * A wikitext table, `{| … |}`, as MediaWiki reads it. Each change returns the whole page it was found in,
 * with nothing outside the change touched, and is refused when it would change the table some other way.
 */
@JsExport
public class Table internal constructor(internal val table: ParsedTable) {

    /** The attributes on the `{|` line, comments left out and trimmed. */
    public val attributes: String
        get() = table.attributes

    /** The value of the attribute [name] on the `{|` line, or `null`. */
    public fun attribute(name: String): String? = table.attribute(name)

    /** How many `:` the table is indented by. */
    public val indent: Int
        get() = table.indent

    /** Whether a `|}` closes the table. */
    public val isClosed: Boolean
        get() = table.isClosed

    /** The caption, `|+ …`, or `null`. */
    public val caption: TableCell?
        get() = table.caption?.let(::TableCell)

    /** The rows, in order. */
    public val rows: Array<TableRow>
        get() = table.rows.map(::TableRow).toTypedArray()

    /** The first row when every cell in it is a header cell, or `null`. */
    public val headerRow: TableRow?
        get() = table.headerRow?.let(::TableRow)

    /** The text of the header row's cell over each column, or none without a header row. */
    public val headers: Array<String>
        get() = table.headers.toTypedArray()

    /** The cells by row and column, spans taken into account; `null` where no cell covers a place. */
    public val grid: Array<Array<TableCell?>>
        get() = table.grid.map { row -> row.map { it?.let(::TableCell) }.toTypedArray() }.toTypedArray()

    /** How many columns the grid has. */
    public val columnCount: Int
        get() = table.columnCount

    /** The cell covering [row] and [column] of the grid, or `null`. */
    public fun cell(row: Int, column: Int): TableCell? = table.cell(row, column)?.let(::TableCell)

    /** The cells under the header [header] in each row after the header row. */
    public fun column(header: String): Array<TableCell?> =
        table.column(header).map { it?.let(::TableCell) }.toTypedArray()

    /** The table as wikitext, from its `{|` to its `|}`. */
    public val markup: Wikitext
        get() = Wikitext(table.markup)

    /** The page with the attributes on the `{|` line replaced by [attributes]. */
    public fun withAttributes(attributes: String): Wikitext = Wikitext(table.withAttributes(attributes))

    /** The page with a row of data cells holding [cells] added last, written as the table writes rows. */
    public fun withRow(cells: Array<String>): Wikitext = Wikitext(table.withRow(*cells))

    /** The page with a row of [cells] added last. */
    public fun withRowOf(cells: Array<NewTableCell>): Wikitext =
        Wikitext(table.withRow(cells.map { it.cell }))

    /** The page with a row of data cells holding [cells] put at [index] among the rows. */
    public fun withRowAt(index: Int, cells: Array<String>): Wikitext =
        Wikitext(table.withRowAt(index, *cells))

    /** The page with a row of [cells] put at [index] among the rows. */
    public fun withRowOfAt(index: Int, cells: Array<NewTableCell>): Wikitext =
        Wikitext(table.withRowAt(index, cells.map { it.cell }))

    /** The page without the row at [index]. */
    public fun withoutRow(index: Int): Wikitext = Wikitext(table.withoutRow(index))

    /**
     * The page with a column added at the right, one of [cells] for each row, each of its row's last kind.
     */
    public fun withColumn(cells: Array<String>): Wikitext = Wikitext(table.withColumn(*cells))

    /** The page with a column of [cells] added at the right, one for each row. */
    public fun withColumnOf(cells: Array<NewTableCell>): Wikitext =
        Wikitext(table.withColumn(cells.map { it.cell }))

    /** The table as wikitext. */
    override fun toString(): String = table.serialize()
}

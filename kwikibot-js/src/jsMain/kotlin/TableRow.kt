import com.fenakhay.kwikibot.wikitext.ops.Table as ParsedTable

/** One row of a table: its `|-` line, when it has one, and its cells. */
@JsExport
public class TableRow internal constructor(internal val row: ParsedTable.Row) {

    /** Where the row is among the table's rows. */
    public val index: Int
        get() = row.index

    /** The attributes on the row's `|-` line, or `""`. */
    public val attributes: String
        get() = row.attributes

    /** The value of the attribute [name] on the row's `|-` line, or `null`. */
    public fun attribute(name: String): String? = row.attribute(name)

    /** The row's cells, in order. */
    public val cells: Array<TableCell>
        get() = row.cells.map(::TableCell).toTypedArray()

    /** Whether every cell in the row is a header cell. */
    public val isHeader: Boolean
        get() = row.isHeader

    /** The row as wikitext. */
    public val markup: Wikitext
        get() = Wikitext(row.markup)

    /** The page with the attributes on this row's `|-` line replaced by [attributes]. */
    public fun withAttributes(attributes: String): Wikitext = Wikitext(row.withAttributes(attributes))

    /** The row as wikitext. */
    override fun toString(): String = row.toString()
}

import com.fenakhay.kwikibot.wikitext.ops.Table as ParsedTable

/** One cell of a table, `| …` or `! …`, or its caption, `|+ …`. */
@JsExport
public class TableCell internal constructor(internal val cell: ParsedTable.Cell) {

    /** Whether it is a header cell, `!`. */
    public val isHeader: Boolean
        get() = cell.isHeader

    /** Whether it is the caption, `|+`. */
    public val isCaption: Boolean
        get() = cell.isCaption

    /** The attributes before the cell's first `|`, or `""`. */
    public val attributes: String
        get() = cell.attributes

    /** The value of the attribute [name], or `null`. */
    public fun attribute(name: String): String? = cell.attribute(name)

    /** What the cell holds as written, its whitespace included. */
    public val content: Wikitext
        get() = Wikitext(cell.content)

    /** The cell's visible text, trimmed. */
    public val text: String
        get() = cell.text

    /** How many rows it spans; 0 for one reaching the last row. */
    public val rowspan: Int
        get() = cell.rowspan

    /** How many columns it spans. */
    public val colspan: Int
        get() = cell.colspan

    /** The tables nested in the cell, in order. */
    public fun tables(): Array<Table> = cell.tables().map(::Table).toTypedArray()

    /** The cell as wikitext, its marker included. */
    public val markup: Wikitext
        get() = Wikitext(cell.markup)

    /**
     * The page with this cell's content replaced by the wikitext [content], escaped where the table would
     * read it; its marker, attributes and whitespace kept.
     */
    public fun withContent(content: String): Wikitext = Wikitext(cell.withContent(content))

    /** The page with this cell's content replaced by [content], written as it is. */
    public fun withContentOf(content: Wikitext): Wikitext = Wikitext(cell.withContent(content.markup))

    /** The page with this cell's attributes replaced by [attributes]; blank ones take them off. */
    public fun withAttributes(attributes: String): Wikitext = Wikitext(cell.withAttributes(attributes))

    /** The cell as wikitext. */
    override fun toString(): String = cell.toString()
}

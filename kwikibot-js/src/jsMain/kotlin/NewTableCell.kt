import com.fenakhay.kwikibot.wikitext.ops.TableBuilder as ParsedTableBuilder

/** A cell for a new row or table: its content, its attributes, and whether it is a header cell. */
@JsExport
public class NewTableCell internal constructor(internal val cell: ParsedTableBuilder.Cell) {

    /** The cell's attributes. */
    public val attributes: String
        get() = cell.attributes

    /** Whether it is a header cell. */
    public val isHeader: Boolean
        get() = cell.isHeader

    /** What the cell holds, before any escaping. */
    public val content: Wikitext
        get() = Wikitext(cell.content)

    /** The content as wikitext. */
    override fun toString(): String = cell.toString()
}

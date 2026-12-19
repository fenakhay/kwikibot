import com.fenakhay.kwikibot.wikitext.ops.TableBuilder as ParsedTableBuilder

/** Writes a new table: `class="wikitable"` unless made plain, one cell to a line unless made inline. */
@JsExport
public class TableBuilder internal constructor() {
    private val builder = ParsedTableBuilder()

    /** Leaves out `class="wikitable"`. */
    public fun plain(): TableBuilder = apply {
        val _ = builder.plain()
    }

    /** Makes the table sortable, or not. */
    public fun sortable(sortable: Boolean = true): TableBuilder = apply {
        val _ = builder.sortable(sortable)
    }

    /** Writes [attributes] on the `{|` line after the class. */
    public fun attributes(attributes: String): TableBuilder = apply {
        val _ = builder.attributes(attributes)
    }

    /** Writes each row's cells on one line, or each on its own. */
    public fun inline(inline: Boolean = true): TableBuilder = apply {
        val _ = builder.inline(inline)
    }

    /** Gives the table the caption [caption], escaped as a cell's text is. */
    public fun caption(caption: String): TableBuilder = apply {
        val _ = builder.caption(caption)
    }

    /** Gives the table the caption [caption], written as it is. */
    public fun captionOf(caption: Wikitext): TableBuilder = apply {
        val _ = builder.caption(caption.markup)
    }

    /** Adds a row of header cells holding [cells]. */
    public fun header(cells: Array<String>): TableBuilder = apply {
        val _ = builder.header(*cells)
    }

    /** Adds a row of data cells holding [cells]. */
    public fun row(cells: Array<String>): TableBuilder = apply {
        val _ = builder.row(*cells)
    }

    /** Adds a row of [cells]. */
    public fun rowOf(cells: Array<NewTableCell>): TableBuilder = apply {
        val _ = builder.row(cells.map { it.cell })
    }

    /** The table as wikitext. Throws when a cell cannot be written. */
    public fun build(): String = builder.build()

    /** The table as parsed wikitext. */
    public fun toWikitext(): Wikitext = Wikitext(builder.toMarkup())
}

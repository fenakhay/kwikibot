import com.fenakhay.kwikibot.wikitext.ops.TableBuilder as ParsedTableBuilder

/**
 * A cell holding the wikitext [content], escaped where the table would read it as markup: every `|` on its
 * first line, every `!` there in a header cell, and a `|` or `!` starting a later line. Throws for attributes
 * that cannot be a cell's.
 */
@JsExport
public fun createTableCell(
    content: String,
    attributes: String = "",
    isHeader: Boolean = false,
): NewTableCell = NewTableCell(ParsedTableBuilder.Cell(content, attributes, isHeader))

/** A cell holding [content], written as it is, and refused when it would be read as more than the cell. */
@JsExport
public fun createTableCellOf(
    content: Wikitext,
    attributes: String = "",
    isHeader: Boolean = false,
): NewTableCell = NewTableCell(ParsedTableBuilder.Cell(content.markup, attributes, isHeader))

/** A builder for a new table, empty. */
@JsExport public fun createTableBuilder(): TableBuilder = TableBuilder()

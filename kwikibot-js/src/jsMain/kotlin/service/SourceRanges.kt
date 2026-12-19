import com.fenakhay.kwikibot.wikitext.SourceRanges as ClientSourceRanges

/** Where the pieces of parsed wikitext sit in its text, from `Wikitext.ranges`. */
@JsExport
public class SourceRanges internal constructor(private val ranges: ClientSourceRanges) {

    /** Where [node] was written, or `null` when it is not part of the wikitext these came from. */
    public fun ofNode(node: Node): SourceRange? = rangeOf(ranges[node.node])

    /** Where [parameter] was written, its name and `=` included for a named one. */
    public fun ofParameter(parameter: Parameter): SourceRange? = rangeOf(ranges[parameter.parameter])

    /** Where [attribute] was written, the whitespace before it included. */
    public fun ofAttribute(attribute: Attribute): SourceRange? = rangeOf(ranges[attribute.attribute])

    /** Where [wikitext], such as a parameter's value, was written. */
    public fun ofWikitext(wikitext: Wikitext): SourceRange? = rangeOf(ranges[wikitext.markup])

    private fun rangeOf(range: IntRange?): SourceRange? = range?.let { SourceRange(it.first, it.last + 1) }
}

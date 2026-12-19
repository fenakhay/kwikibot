/** Where a piece of wikitext sits in the text it writes back as: from [start] up to just before [end]. */
@JsExport
public class SourceRange
internal constructor(
    /** Where it starts, counted in UTF-16 code units as JavaScript counts them. */
    public val start: Int,
    /** Where it ends, just past its last code unit. */
    public val end: Int,
)

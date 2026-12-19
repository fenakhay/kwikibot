/** The common flags read off a command line, and what they left. */
@JsExport
public class ParsedCommandLine
internal constructor(
    /** The common flags. */
    public val options: CommonOptions,
    /** Everything else, in the order it came, for the bot to read itself. */
    public val rest: Array<String>,
)

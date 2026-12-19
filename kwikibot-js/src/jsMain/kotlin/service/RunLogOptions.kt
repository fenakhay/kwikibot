/** Where a run's log goes. Each may be a file, a function or neither, which writes none of that record. */
@JsExport
public external interface RunLogOptions {
    /** The file to add unified diffs to, for edits computed in a dry run and edits saved. Node only. */
    public val diffFile: String?

    /** The file to add skip records to, one JSON object per line. Node only. */
    public val skipFile: String?

    /** Takes the diffs as they are written, in place of [diffFile]. */
    public val onDiff: ((text: String) -> Unit)?

    /** Takes the skip records as they are written, in place of [skipFile]. */
    public val onSkip: ((text: String) -> Unit)?

    /** How many unchanged lines to show either side of a change in a diff; 3 unless given. */
    public val context: Int?

    /** The wiki's namespaces, for naming pages the way it does; the canonical English ones unless given. */
    public val namespaces: Namespaces?
}

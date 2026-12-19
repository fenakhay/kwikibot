/** The options of `undo`. */
@JsExport
public external interface UndoOptions {
    /** The edit summary. */
    public val summary: String?

    /** The older end of the range to undo. Only the one revision unless given. */
    public val through: Double?
}

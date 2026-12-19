/** The options of `editForm`. What is left out is left alone. */
@JsExport
public external interface EditFormOptions {
    /** Spellings to set, by language code. */
    public val representations: Record<String, String>?

    /** The form's grammatical features in full, replacing its own. */
    public val grammaticalFeatures: Array<String>?

    /** The languages whose spelling to remove. */
    public val removeRepresentations: Array<String>?

    /** The revision of the lexeme the change was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

/** The options of `editSense`. What is left out is left alone. */
@JsExport
public external interface EditSenseOptions {
    /** Glosses to set, by language code. */
    public val glosses: Record<String, String>?

    /** The languages whose gloss to remove. */
    public val removeGlosses: Array<String>?

    /** The revision of the lexeme the change was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

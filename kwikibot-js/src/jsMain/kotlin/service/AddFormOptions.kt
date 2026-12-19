/** The options of `addForm`. */
@JsExport
public external interface AddFormOptions {
    /** The items that make it this form, such as plural or genitive. None unless given. */
    public val grammaticalFeatures: Array<String>?

    /** Statements about the form, by property, none of them with an id. None unless given. */
    public val statements: Record<String, Array<Claim>>?

    /** The revision of the lexeme the form was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

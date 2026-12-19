/** The options of `addSense`. */
@JsExport
public external interface AddSenseOptions {
    /** Statements about the sense, by property, none of them with an id. None unless given. */
    public val statements: Record<String, Array<Claim>>?

    /** The revision of the lexeme the sense was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

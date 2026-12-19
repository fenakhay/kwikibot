/** One choice offered to a person. */
@JsExport
public external interface Choice {
    /** The single character that selects it, matched case-insensitively. */
    public val key: String

    /** What it does, shown in the prompt. */
    public val label: String

    /** What selecting it yields. */
    public val value: String
}

/** Something a run stopped to ask a person. */
@JsExport
public external interface Question {
    /** The question itself. */
    public val title: String

    /** What saying yes does, and what saying no does. */
    public val summary: String?

    /** What is about to change, as a unified diff, when there is one to show. */
    public val diff: String?

    /** Which run asks, filled in by the fleet for whoever answers; a bot leaves it out. */
    public val runId: Double?
}

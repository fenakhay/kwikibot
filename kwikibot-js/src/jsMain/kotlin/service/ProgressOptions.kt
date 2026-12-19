/** What a progress display shows, and where. */
@JsExport
public external interface ProgressOptions {
    /** How many pages the run will see, when known, for a bar and the time left. */
    public val total: Int?

    /** Takes the line as it is drawn; standard error, or the console in a browser, unless given. */
    public val write: ((text: String) -> Unit)?

    /**
     * Whether to draw anything. Unless given: on standard error, only while it is a terminal, so that a run
     * whose standard error goes to a file draws nothing there; with [write], always.
     */
    public val enabled: Boolean?

    /**
     * The widest the line may be; unless given, the terminal's width as it is resized, or 100 away from one.
     */
    public val width: Int?

    /** How many edits the run may make at most, at which it stops; the time left counts on it. */
    public val maxEdits: Int?

    /** What the time is, in milliseconds, for the rate and the redraws; the system's clock unless given. */
    public val now: (() -> Double)?
}

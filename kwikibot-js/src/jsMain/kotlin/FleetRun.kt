import com.fenakhay.kwikibot.fleet.RunView

/** One run, as a fleet sees it. */
@JsExport
public class FleetRun internal constructor(private val view: RunView) {

    /** What the fleet calls it. */
    public val id: Double
        get() = view.id.toDouble()

    /** Whose it is. */
    public val bot: String
        get() = view.botId

    /** `"queued"`, `"running"`, `"waiting"`, `"done"`, `"failed"`, `"cancelled"` or `"declined"`. */
    public val status: RunStatus
        get() = view.status.name.lowercase().unsafeCast<RunStatus>()

    /** How many items it said it had to do. */
    public val expected: Int
        get() = view.expected

    /** How many pages it has handled. */
    public val seen: Int
        get() = view.seen

    /** How many of them it saved. */
    public val saved: Int
        get() = view.saved

    /** Why it stopped before doing everything, if it did. */
    public val stoppedBecause: String?
        get() = view.stoppedBecause

    /** What went wrong, if something did. */
    public val failure: String?
        get() = view.failure

    /** Whether the run is over, however it ended. */
    public val isFinished: Boolean
        get() = view.status.isFinished
}

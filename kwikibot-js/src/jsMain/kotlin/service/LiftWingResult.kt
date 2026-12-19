/** What LiftWing answered for one revision: its score, or why it has none. */
@JsExport
public class LiftWingResult<out T>
internal constructor(
    /** The revision asked about. */
    public val revision: Double,
    /** The score, or `null` when the revision could not be scored. */
    public val score: T?,
    /** Why the revision could not be scored, or `null` when it was. */
    public val unscorable: Unscorable?,
)

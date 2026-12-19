import kotlin.js.Date

/** How a shared stop reads. */
@JsExport
public external interface SharedStopOptions {
    /** How often to look, in milliseconds; a minute unless given. */
    public val every: Double?

    /** How long an answer stays good once it can no longer be refreshed, in milliseconds; 5 minutes. */
    public val staleAfter: Double?

    /** What the time is, so a test can say rather than wait; the system's clock unless given. */
    public val now: (() -> Date)?
}

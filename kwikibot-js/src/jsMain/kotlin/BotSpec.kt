/** A bot a fleet can run. */
@JsExport
public external interface BotSpec {
    /** Stable and lowercase. It names the bot in everything a fleet reports. */
    public val id: String

    /** One sentence on what it does. */
    public val description: String?

    /** Which account it edits as, by its name in [FleetOptions.accounts], or the default one. */
    public val account: String?

    /** When `serve` runs it. */
    public val schedule: Schedule?

    /**
     * Does the work, and may return a promise. A rejection fails this run only, and a [DeclinedError] says
     * somebody answered no.
     */
    public val run: (context: RunContext) -> Awaitable<Ignored>
}

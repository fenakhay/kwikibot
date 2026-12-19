import kotlin.js.Date

/** What a fleet is opened with by `createFleetWith`, which is everything a fleet can be told. */
@JsExport
public external interface FleetHostOptions {
    /** Where the bots' wikis come from. Closing the fleet leaves them open. */
    public val accounts: Accounts

    /** Which wiki they edit. */
    public val endpoint: Endpoint

    /** What every run answers to; nothing unless given. */
    public val stop: StopPolicy?

    /** Where runs may write files, each under `<bot>/<run>`. Nowhere unless given. Node only. */
    public val directory: String?

    /** Who answers a run's question, and may return a promise. Without it, the answer is no. */
    public val onQuestion: ((bot: String, question: Question) -> Awaitable<Boolean>)?

    /** What the time is, for schedules; the system's clock unless given. */
    public val now: (() -> Date)?

    /** Takes each line the bots say, prefixed by the bot's id. */
    public val onLine: ((line: String) -> Unit)?

    /**
     * How often a run that hands pages to `outcomes` says how far it has got, in milliseconds; 30 seconds
     * unless given.
     */
    public val heartbeat: Double?
}

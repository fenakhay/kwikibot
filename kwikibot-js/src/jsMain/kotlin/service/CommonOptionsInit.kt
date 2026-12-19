/** The flags most bots take, as a TypeScript author sets them. */
@JsExport
public external interface CommonOptionsInit {
    /** Whether to save edits. A run is a dry run without it. */
    public val save: Boolean?

    /** How many pages to work through at most. */
    public val limit: Int?

    /** Where to write diffs. */
    public val diffLog: String?

    /** Where to write the pages left alone. */
    public val skipLog: String?

    /** The page that stops the bot when it says anything but `false`. */
    public val stopPage: String?

    /** The least time between reads, in milliseconds. */
    public val readDelay: Double?

    /** The least time between writes, in milliseconds. */
    public val writeDelay: Double?

    /** How many requests may be in flight at once. */
    public val httpConnections: Int?

    /** Where an operator can be reached, for the user agent. */
    public val contact: String?

    /** Where the run records what it has done. */
    public val state: String?

    /** Whether to carry on from where a run into [state] stopped. Needs [state]. */
    public val resume: Boolean?

    /** Whether to save as an account outside the bot group, for a trial. Needs [save] and [limit]. */
    public val trial: Boolean?

    /** The version of the bot's logic [state] is for; a state written under another starts afresh. */
    public val stateVersion: String?

    /** Whether to work through only the pages that failed in runs into [state]. Needs [state]. */
    public val retryFailures: Boolean?

    /**
     * Where to write a report of the run when it finishes, in the format [reportFormat] names, or else the
     * one its extension does: `.wiki` or `.txt`, `.md`, `.html` or `.htm`. Node only.
     */
    public val report: String?

    /**
     * The format to write [report] in, whatever its name. Needs [report]. Making the flags throws an
     * `IllegalArgumentException` when [report] has neither this nor a name that says its format.
     */
    public val reportFormat: ReportFormat?

    /** Whether to show each edit's diff and ask on the terminal before saving it. Needs [save]. Node only. */
    public val ask: Boolean?

    /** Whether to stop when the bot's talk page has a message it has not seen. */
    public val stopOnMessage: Boolean?

    /** Leave alone a page edited less than this many milliseconds ago. */
    public val skipEditedWithin: Double?

    /** Leave alone a page whose last edit is by one of these accounts. */
    public val skipLastEditors: Array<String>?
}

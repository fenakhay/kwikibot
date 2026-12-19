/** How failed requests are retried. */
@JsExport
public external interface RetryOptions {
    /** How many times a request may be retried before the failure is raised; 5 unless given. */
    public val maxRetries: Int?

    /** The wait before the first retry, in milliseconds; 1000 unless given. */
    public val initialDelay: Double?

    /** The ceiling each doubling of the wait is capped at, in milliseconds; 120000 unless given. */
    public val maxDelay: Double?
}

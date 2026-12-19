/** How a run reads and writes. Anything left out keeps the run's own default. */
@JsExport
public class RunSettings(
    /** How many pages, or batches, a run works on at once. */
    public val readConcurrency: Int? = null,
    /** How many edits it has in flight at once. */
    public val writeConcurrency: Int? = null,
    /** How many pages it reads per request. */
    public val readBatch: Int? = null,
)

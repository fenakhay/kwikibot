import kotlin.js.Date

/** The options of `mergeHistory`. */
@JsExport
public external interface MergeHistoryOptions {
    /** Merge only revisions at or before this moment. The whole history unless given. */
    public val upTo: Date?

    /** The log summary. */
    public val reason: String?
}

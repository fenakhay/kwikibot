/** The options of `delete`. */
@JsExport
public external interface DeleteOptions {
    /** The deletion summary, which the log records. */
    public val reason: String?

    /** Whether to delete the page's talk page with it, `false` unless given. */
    public val deleteTalk: Boolean?

    /** `"no-change"`, `"preferences"`, the default, `"watch"` or `"unwatch"`. */
    public val watchlist: WatchMode?
}

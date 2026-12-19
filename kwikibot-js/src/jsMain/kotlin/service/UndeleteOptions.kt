/** The options of `undelete`. */
@JsExport
public external interface UndeleteOptions {
    /** The log summary. */
    public val reason: String?

    /** Whether to restore the page's talk page with it, `false` unless given. */
    public val undeleteTalk: Boolean?

    /** `"no-change"`, `"preferences"`, the default, `"watch"` or `"unwatch"`. */
    public val watchlist: WatchMode?
}

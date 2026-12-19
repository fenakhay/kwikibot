/** The options of `protect`. */
@JsExport
public external interface ProtectOptions {
    /** The log summary. */
    public val reason: String?

    /** Whether to protect the pages this one transcludes too, `false` unless given. */
    public val cascade: Boolean?

    /** `"no-change"`, `"preferences"`, the default, `"watch"` or `"unwatch"`. */
    public val watchlist: WatchMode?
}

/** The options of `move`. */
@JsExport
public external interface MoveOptions {
    /** The log summary. */
    public val reason: String?

    /**
     * Whether to leave a redirect behind, `true` unless given; `false` needs the `suppressredirect` right.
     */
    public val leaveRedirect: Boolean?

    /** Whether to move the talk page with it, `true` unless given. */
    public val moveTalk: Boolean?

    /** Whether to move its subpages with it, `false` unless given. */
    public val moveSubpages: Boolean?

    /** `"no-change"`, `"preferences"`, the default, `"watch"` or `"unwatch"`. */
    public val watchlist: WatchMode?
}

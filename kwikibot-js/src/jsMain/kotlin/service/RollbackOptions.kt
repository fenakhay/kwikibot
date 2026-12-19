/** The options of `rollback`. */
@JsExport
public external interface RollbackOptions {
    /** The edit summary, the wiki's own unless given. */
    public val summary: String?

    /** Whether to mark the reverted edits and the revert as a bot's, `true` unless given. */
    public val markBot: Boolean?

    /** `"no-change"`, `"preferences"`, the default, `"watch"` or `"unwatch"`. */
    public val watchlist: WatchMode?
}

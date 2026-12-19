/** The options of `newPageStats`. */
@JsExport
public external interface NewPageStatsOptions {
    /** Which namespace's backlog, by number, the main one unless given. */
    public val namespace: Int?

    /** Count only pages created by these accounts in `matching`, at most `maxCreators`. */
    public val creators: Array<String>?

    /** Whether to leave this account's own pages out of `matching`, `false` unless given. */
    public val hideOwnPages: Boolean?
}

/** The options of `newPages`. */
@JsExport
public external interface NewPagesOptions {
    /** Which namespace's new pages, by number, the main one unless given. */
    public val namespace: Int?

    /** `"unreviewed"`, the default, `"reviewed"` or `"all"`. */
    public val reviewed: NewPagesReviewed?

    /** Whether to include redirects, `false` unless given. */
    public val redirects: Boolean?

    /** Only pages created by these accounts, at most `maxCreators`. */
    public val creators: Array<String>?

    /** Whether to leave out pages this account created, `false` unless given. */
    public val hideOwnPages: Boolean?

    /**
     * `"newest-first"`, the default, `"oldest-first"`, or, each stopping after one batch of at most 200
     * pages, `"newest-review-first"` or `"oldest-review-first"`.
     */
    public val order: NewPagesOrder?

    /** How many to give before stopping. */
    public val limit: Int?
}

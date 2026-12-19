/** The options of `applyTags`, which needs a tag to add or remove and something to put it on. */
@JsExport
public external interface ApplyTagsOptions {
    /** The tags to apply. */
    public val add: Array<String>?

    /** The tags to take off. */
    public val remove: Array<String>?

    /** Revision ids to tag. */
    public val revisions: Array<Double>?

    /** Recent-changes ids to tag. */
    public val recentChanges: Array<Double>?

    /** Log ids to tag. */
    public val logEntries: Array<Double>?

    /** Why, which is recorded in the tag log. */
    public val reason: String?
}

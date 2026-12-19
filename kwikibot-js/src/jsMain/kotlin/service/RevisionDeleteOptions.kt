/** The options of `revisionDelete`, which needs [hide] or [show] to have something in it. */
@JsExport
public external interface RevisionDeleteOptions {
    /** What to hide, from `"content"`, `"comment"` and `"user"`. */
    public val hide: Array<RevisionPart>?

    /** What to restore, from `"content"`, `"comment"` and `"user"`. */
    public val show: Array<RevisionPart>?

    /** The log summary. */
    public val reason: String?

    /** Whether to hide it from administrators too, which needs the `suppressrevision` right. */
    public val suppress: Boolean?
}

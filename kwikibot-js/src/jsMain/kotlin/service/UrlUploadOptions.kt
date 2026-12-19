/** The options of `uploadFromUrl`. */
@JsExport
public external interface UrlUploadOptions {
    /** The upload summary. */
    public val comment: String?

    /** The description page to create. Left to the wiki unless given. */
    public val text: String?

    /** Whether to acknowledge every warning in advance, `false` unless given. */
    public val ignoreWarnings: Boolean?
}

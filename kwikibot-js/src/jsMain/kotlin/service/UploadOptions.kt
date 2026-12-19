/** The options of `upload`. */
@JsExport
public external interface UploadOptions {
    /** The upload summary. */
    public val comment: String?

    /** The description page to create. Left to the wiki unless given. */
    public val text: String?

    /** Whether to acknowledge every warning in advance, `false` unless given. */
    public val ignoreWarnings: Boolean?

    /** How many bytes go in one request, `defaultChunk` unless given. */
    public val chunkSize: Int?
}

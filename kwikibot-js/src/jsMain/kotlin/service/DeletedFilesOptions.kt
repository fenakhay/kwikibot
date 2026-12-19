/** The options of `deletedFiles`. */
@JsExport
public external interface DeletedFilesOptions {
    /** The name to start at, inclusive. */
    public val from: String?

    /** The name to stop at, inclusive. */
    public val to: String?

    /** Only names beginning with this. */
    public val prefix: String?

    /** How many to give before stopping. */
    public val limit: Int?
}

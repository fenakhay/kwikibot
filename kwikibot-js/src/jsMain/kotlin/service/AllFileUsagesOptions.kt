/** The options of `allFileUsages`, whose targets are all files. */
@JsExport
public external interface AllFileUsagesOptions {
    /** The file to start at, inclusive. */
    public val from: String?

    /** The file to stop at, inclusive. */
    public val to: String?

    /** Only files beginning with this. */
    public val prefix: String?

    /** Whether to give each file once, `true` unless given. */
    public val unique: Boolean?

    /** How many to give before stopping. */
    public val limit: Int?
}

/** The options of `allUsers`. */
@JsExport
public external interface AllUsersOptions {
    /** The account name to start at. */
    public val from: String?

    /** The account name to stop at. */
    public val to: String?

    /** Only accounts beginning with this. */
    public val prefix: String?

    /** Only accounts in these groups. */
    public val group: Array<String>?

    /** Whether to skip accounts that have never edited, which on a large wiki is most of them. */
    public val withEditsOnly: Boolean?

    /** Whether to skip the accounts a wiki auto-creates for logged-out editors. */
    public val excludeTemporary: Boolean?

    /** How many to give before stopping. */
    public val limit: Int?
}

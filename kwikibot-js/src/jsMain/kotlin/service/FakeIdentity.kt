/** Who a fake wiki says is logged in. */
@JsExport
public external interface FakeIdentity {
    /** The account name. */
    public val name: String

    /** The account's id; 1 unless given, and 0 means anonymous. */
    public val id: Double?

    /** The groups it is in; none unless given. */
    public val groups: Array<String>?

    /** The rights it has; none unless given. */
    public val rights: Array<String>?
}

/** An account, or an anonymous user. */
@JsExport
public class User
internal constructor(
    /** The account name, or the address an anonymous user edits from. */
    public val name: String,
    /** The groups the account is in, `"*"` included. */
    public val groups: Array<String>,
    /** The rights the account has. */
    public val rights: Array<String>,
    /** Whether the user is not logged in. */
    public val isAnonymous: Boolean,
)

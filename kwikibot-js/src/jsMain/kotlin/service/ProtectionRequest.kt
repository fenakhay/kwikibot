import kotlin.js.Date

/** One restriction to put on a page with `protect`. */
@JsExport
public external interface ProtectionRequest {
    /** The action to restrict, such as `"edit"` or `"move"`. */
    public val action: String

    /** The group that may still do it, such as `"sysop"` or `"autoconfirmed"`. */
    public val level: String

    /** When the restriction lapses. It does not unless given. */
    public val expiry: Date?

    /** Whether it propagates to transcluded pages, `false` unless given. */
    public val cascading: Boolean?
}

import kotlin.js.Date

/** The options of `block`. */
@JsExport
public external interface BlockOptions {
    /** When the block ends. It does not unless given. */
    public val expiry: Date?

    /**
     * Whether to block only logged-out edits from this address, which leaves it usable by account holders.
     */
    public val anonymousOnly: Boolean?

    /** Whether to stop new accounts being made from it, `true` unless given. */
    public val preventAccountCreation: Boolean?

    /** Whether to extend the block to addresses the account then uses, `true` unless given. */
    public val autoBlock: Boolean?
}

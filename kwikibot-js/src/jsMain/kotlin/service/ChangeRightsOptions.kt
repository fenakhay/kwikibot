/** The options of `changeRights`, which needs [add] or [remove] to have something in it. */
@JsExport
public external interface ChangeRightsOptions {
    /** The groups to add. */
    public val add: Array<String>?

    /** The groups to take away. */
    public val remove: Array<String>?

    /** The log summary. */
    public val reason: String?

    /** How long the added memberships last, as MediaWiki spells durations. Permanent unless given. */
    public val expiry: String?
}

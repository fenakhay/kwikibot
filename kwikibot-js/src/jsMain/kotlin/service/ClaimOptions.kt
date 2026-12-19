/** What a statement says beyond its main snak. */
@JsExport
public external interface ClaimOptions {
    /**
     * Wikibase's id for the statement, which makes saving it replace the one with that id. In `Claim.copy`,
     * `null` here, or on [qualifiers] or [references], clears it, and leaving it out keeps it.
     */
    public val id: String?

    /** `"preferred"`, `"normal"` or `"deprecated"`; `"normal"` for a new statement unless given. */
    public val rank: StatementRank?

    /** Conditions on the assertion: a point in time, a place. */
    public val qualifiers: Array<Snak>?

    /** The sources cited for it. */
    public val references: Array<Reference>?
}

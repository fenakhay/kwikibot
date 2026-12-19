/** The options of `checkConstraints` and `checkStatementConstraints`. */
@JsExport
public external interface CheckConstraintsOptions {
    /**
     * What to report, `["violation", "warning", "suggestion", "bad-parameters"]` unless given, which is what
     * is wrong. An empty list, or `"unknown"`, rejects before anything is sent.
     */
    public val statuses: Array<ConstraintStatus>?
}

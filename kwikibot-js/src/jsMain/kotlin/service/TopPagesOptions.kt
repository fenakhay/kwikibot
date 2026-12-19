/** Which ranking of the most viewed pages. */
@JsExport
public external interface TopPagesOptions {
    /** `"all-access"` unless given. */
    public val access: PageviewAccess?

    /** `"daily"` for the day, unless given; `"monthly"` for the month it falls in. */
    public val granularity: PageviewGranularity?
}

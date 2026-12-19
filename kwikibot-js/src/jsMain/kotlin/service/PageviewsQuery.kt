/** What is counted: by how long, how readers came, and who they were. */
@JsExport
public external interface PageviewsQuery {
    /** `"daily"` unless given; `"hourly"` counts a whole project only. */
    public val granularity: PageviewGranularity?

    /** `"all-access"` unless given. */
    public val access: PageviewAccess?

    /** `"user"`, people, unless given. */
    public val agent: PageviewAgent?
}

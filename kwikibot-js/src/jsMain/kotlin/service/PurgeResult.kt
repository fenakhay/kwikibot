/** What a purge did to one page. */
@JsExport
public external interface PurgeResult {
    /** The page, as the wiki writes its title. */
    public val title: String

    /** `"purged"`, `"not-purged"` for a page the wiki left alone, `"missing"` or `"invalid"`. */
    public val status: String
}

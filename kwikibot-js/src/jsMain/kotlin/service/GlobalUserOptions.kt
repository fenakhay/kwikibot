/** The options of `globalUser`. */
@JsExport
public external interface GlobalUserOptions {
    /**
     * What to read beyond the id, home wiki and registration, from `"groups"`, `"rights"`, `"edit-count"`,
     * `"merged"` and `"unattached"`. The groups and the edit count unless given: `"merged"` and
     * `"unattached"` list every local account, hundreds for an account that has been around for years.
     */
    public val properties: Array<GlobalUserProperty>?
}

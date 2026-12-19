/** The options of `importPage`. */
@JsExport
public external interface ImportPageOptions {
    /** Whether to bring every revision rather than only the latest, `true` unless given. */
    public val fullHistory: Boolean?

    /** Whether to bring the templates the page uses as well, `false` unless given. */
    public val includeTemplates: Boolean?

    /** Import beneath this title instead of at the page's own. */
    public val rootPage: String?

    /** The log summary. */
    public val summary: String?
}

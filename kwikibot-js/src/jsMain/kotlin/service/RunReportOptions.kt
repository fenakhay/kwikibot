/** What a report of a run is written in, and how much of it shows. */
@JsExport
public external interface RunReportOptions {
    /**
     * The markup to write: `"wikitext"` to save on a wiki page, `"markdown"` for an issue or a pull request,
     * `"html"` for one file to open in a browser.
     */
    public val format: ReportFormat

    /** How many pages to show a diff for at most, the rest listed by title; 50 unless given. */
    public val maxDiffs: Int?

    /** How many unchanged lines to show either side of a change in a diff; 3 unless given. */
    public val context: Int?

    /** The report's heading, as plain text; `"Run report"` unless given. */
    public val title: String?

    /** The wiki's namespaces, for naming pages the way it does; the canonical English ones unless given. */
    public val namespaces: Namespaces?
}

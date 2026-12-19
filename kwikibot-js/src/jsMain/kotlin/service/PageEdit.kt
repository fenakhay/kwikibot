/** The edit a bot decided to make to one page. */
@JsExport
public external interface PageEdit {
    /** The new text: of the whole page, or of [section] when one is named. */
    public val text: String

    /** The edit summary, which is what a watchlist reader sees. */
    public val summary: String

    /** Whether to mark it minor; not unless given. */
    public val minor: Boolean?

    /** Change tags to mark the edit with, each one the wiki has defined for manual use. */
    public val tags: Array<String>?

    /**
     * The section [text] replaces, by the index `RenderService.sections` reports, or `"new"` to add one with
     * [sectionTitle] as its heading, or the summary. The whole page unless given.
     */
    public val section: String?

    /**
     * Whether the page must not exist yet, so the edit is refused rather than overwriting one created in the
     * meantime. Set on every edit `createMissing` makes.
     */
    public val createOnly: Boolean?

    /** The heading of a new section, for a [section] of `"new"`; the summary is the heading unless given. */
    public val sectionTitle: String?

    /** Whether to flag the edit as a bot's; `false` shows it to everyone. Flagged when the account may. */
    public val bot: Boolean?

    /**
     * The guards this edit is checked by in place of the run's, as `--guard` writes them: `"all"`, `"none"`
     * or `"shrink=0.2,categories"`. The run's unless given.
     */
    public val guards: String?
}

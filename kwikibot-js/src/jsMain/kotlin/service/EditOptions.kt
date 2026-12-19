/**
 * What one edit says. Exactly one of [text], [appendText] and [prependText] is required, and a contradictory
 * edit rejects before anything is sent.
 */
@JsExport
public external interface EditOptions {
    /** The full new wikitext. */
    public val text: String?

    /** Text to add at the end of the page instead of replacing it. */
    public val appendText: String?

    /** Text to add at the start of the page instead of replacing it. */
    public val prependText: String?

    /** The edit summary. */
    public val summary: String?

    /** Whether to mark the edit minor, `false` unless given. */
    public val minor: Boolean?

    /**
     * Whether to flag the edit as a bot's, hiding it from default recent-changes views, `true` unless given.
     */
    public val bot: Boolean?

    /**
     * The revision the edit was computed from, a page's `revision`, so that the wiki can detect a conflict.
     */
    public val baseRevision: Double?

    /** Whether to refuse to create the page if it does not exist. */
    public val noCreate: Boolean?

    /** Whether to refuse to edit the page if it already exists. */
    public val createOnly: Boolean?

    /** Change tags to attach to the edit. */
    public val tags: Array<String>?

    /** Which section to edit: a section's `index` from `wiki.render.sections`, or `"new"` to start one. */
    public val section: String?

    /** The heading of a `section: "new"` edit. Meaningless on any other section. */
    public val sectionTitle: String?

    /**
     * What the edit does to the account's watchlist: `"no-change"`, `"preferences"`, the default, `"watch"`
     * or `"unwatch"`.
     */
    public val watchlist: WatchMode?

    /** How long to watch the page for, as MediaWiki spells durations: `"1 month"`. Forever unless given. */
    public val watchlistExpiry: String?
}

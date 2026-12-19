/** What a fake wiki's pages start as, and how they answer. */
@JsExport
public external interface FakePageServiceOptions {
    /** The pages it starts with, by title, prefix included. None unless given. */
    public val pages: Record<String, String>?

    /** The database name of the wiki its pages belong to; `"testwiki"` unless given. */
    public val wiki: String?

    /** A refusal to give instead of applying an edit to the page [title], or `null` to apply it. */
    public val refuse: ((title: String) -> FakeRefusal?)?

    /** The error to fail every edit with, for testing a bot's failure path. */
    public val failWith: (() -> FakeFailure)?

    /** What expanding wikitext makes of it, with the page it is expanded on. The text itself unless given. */
    public val expand: ((wikitext: String, title: String?) -> String)?
}

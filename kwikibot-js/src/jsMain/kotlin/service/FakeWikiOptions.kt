/** What a fake wiki is made of. */
@JsExport
public external interface FakeWikiOptions {
    /** Its pages, to read back what was saved; an empty `FakePageService` unless given. */
    public val pages: FakePageService?

    /** Its database name; `"testwiki"` unless given. */
    public val id: String?

    /** The namespaces titles are parsed against; the canonical English ones unless given. */
    public val namespaces: Namespaces?

    /** Who it says is logged in; a bot called `TestBot` unless given. */
    public val identity: FakeIdentity?

    /**
     * What `wiki.call`, `wiki.callPaged`, `wiki.tokens` and `wiki.paramInfo` talk to. Unless given, one that
     * refuses, so a test cannot reach the network by accident.
     */
    public val transport: MockTransport?

    /**
     * A wiki to take `lists`, `revisions`, `users`, `logs`, `render` and `meta` from, such as one opened with
     * `globalThis.fetch` stubbed. Unless given, using one of them rejects, saying the fake does not implement
     * it.
     */
    public val services: Wiki?
}

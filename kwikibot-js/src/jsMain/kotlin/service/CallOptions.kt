/** How `wiki.call` sends a request. */
@JsExport
public external interface CallOptions {
    /**
     * Whether this changes the wiki, which sends it by POST and paces it as a write. `false` unless given.
     */
    public val write: Boolean?

    /** Whether a response cache may answer it, `true` unless given. */
    public val cacheable: Boolean?
}

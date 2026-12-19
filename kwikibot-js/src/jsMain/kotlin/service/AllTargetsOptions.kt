/** The options of `allLinkTargets`, `allRedirectTargets` and `allTransclusionTargets`. */
@JsExport
public external interface AllTargetsOptions {
    /**
     * Which namespace to walk, by number. The main one unless given, or the template one for
     * `allTransclusionTargets`.
     */
    public val namespace: Int?

    /** The title to start at, inclusive. */
    public val from: String?

    /** The title to stop at, inclusive. */
    public val to: String?

    /** Only titles beginning with this. */
    public val prefix: String?

    /**
     * Whether to give each target once, `true` unless given. Otherwise a title linked a thousand times
     * arrives a thousand times.
     */
    public val unique: Boolean?

    /** How many to give before stopping. */
    public val limit: Int?
}

/** How a recording context behaves. */
@JsExport
public external interface RecordingOptions {
    /** What the bot answers to; nothing unless given. */
    public val stopPolicy: StopPolicy?

    /** The common flags to give it. */
    public val options: CommonOptions?

    /** The rest of its command line. */
    public val arguments: Array<String>?

    /** Where it may write files. */
    public val directory: String?

    /** What to say to a question; no unless given. */
    public val answer: ((question: Question) -> Boolean)?
}

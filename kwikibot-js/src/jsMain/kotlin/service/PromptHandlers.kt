/** A prompt written in JavaScript. Each function may return a promise. */
@JsExport
public external interface PromptHandlers {
    /** Whether there is a person to ask; `true` unless given. */
    public val isInteractive: Boolean?

    /** Asks a yes-or-no question. */
    public val confirm: (question: String, fallback: Boolean) -> Awaitable<Boolean>

    /** Asks for one of [choices], and answers with its value. */
    public val choose: (question: String, choices: Array<Choice>) -> Awaitable<String>

    /** Asks for a line of text. */
    public val text: (question: String, fallback: String) -> Awaitable<String>
}

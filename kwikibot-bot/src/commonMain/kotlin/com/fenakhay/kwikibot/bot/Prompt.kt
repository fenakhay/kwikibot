package com.fenakhay.kwikibot.bot

/**
 * Asking a person something, and what to do when no person is present.
 *
 * A prompt that reads the terminal blocks indefinitely when a process runs unattended, so [NonInteractive] is
 * a full implementation rather than a stub: it answers with a configured default and counts the questions it
 * answered.
 *
 * ```
 * val prompt = if (System.console() != null) TerminalPrompt() else NonInteractive(answer = false)
 * ```
 */
public interface Prompt {

    /** Whether there is a person to ask. */
    public val isInteractive: Boolean

    /** Asks a yes-or-no question. */
    public suspend fun confirm(question: String, default: Boolean = false): Boolean

    /** Asks for one of [choices]. */
    public suspend fun choose(question: String, choices: List<Choice<String>>): String

    /** Asks for a line of text. */
    public suspend fun text(question: String, default: String = ""): String
}

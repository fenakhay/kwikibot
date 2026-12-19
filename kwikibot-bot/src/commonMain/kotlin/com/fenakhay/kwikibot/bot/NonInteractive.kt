package com.fenakhay.kwikibot.bot

/**
 * A prompt with no person behind it.
 *
 * Every question is answered with the configured default and counted. A bot can check [asked] afterwards and
 * say in its report how many decisions it made on the operator's behalf, which is the honest version of "it
 * ran unattended".
 */
public class NonInteractive(
    private val answer: Boolean = false,
    private val textAnswer: String = "",
) : Prompt {

    /** How many questions were answered without anybody being asked. */
    public var asked: Int = 0
        private set

    override val isInteractive: Boolean
        get() = false

    override suspend fun confirm(question: String, default: Boolean): Boolean {
        asked++
        return answer
    }

    /** The first choice, because a caller that lists options puts the safe one first. */
    override suspend fun choose(question: String, choices: List<Choice<String>>): String {
        asked++
        return choices.first().value
    }

    override suspend fun text(question: String, default: String): String {
        asked++
        return textAnswer.ifEmpty { default }
    }
}

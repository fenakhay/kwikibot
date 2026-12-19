package com.fenakhay.kwikibot.bot

/**
 * A prompt with the answers written down in advance.
 *
 * For tests, and for a run that has been through the questions once already and knows what it wants. Running
 * out of answers falls back to [fallback] rather than blocking. An empty answer is the Enter key, as it is at
 * a terminal: it takes the question's default, or the first choice.
 */
public class ScriptedPrompt(
    answers: List<String>,
    private val fallback: Prompt = NonInteractive(),
) : Prompt {

    private val remaining = ArrayDeque(answers)

    override val isInteractive: Boolean
        get() = false

    override suspend fun confirm(question: String, default: Boolean): Boolean {
        val answer = remaining.removeFirstOrNull() ?: return fallback.confirm(question, default)
        return if (answer.isEmpty()) default else answer.lowercase() in setOf("y", "yes", "true")
    }

    override suspend fun choose(question: String, choices: List<Choice<String>>): String {
        val answer = remaining.removeFirstOrNull() ?: return fallback.choose(question, choices)
        val chosen = choices.firstOrNull { answer.startsWith(it.key, ignoreCase = true) }
        return (chosen ?: choices.first()).value
    }

    override suspend fun text(question: String, default: String): String {
        val answer = remaining.removeFirstOrNull() ?: return fallback.text(question, default)
        return answer.ifEmpty { default }
    }
}

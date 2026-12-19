package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.net.displayable

/**
 * A prompt that reads the terminal.
 *
 * On the JVM and natively the read blocks a thread kept for that, not the caller's, so other coroutines on
 * the caller's thread go on while a person thinks. On Node it waits on `readline` instead, which keeps
 * whatever it has read ahead for the next question. A read that has begun ends only when a line comes.
 *
 * If standard input reaches its end — a closed pipe, a job sent to the background — the default is taken
 * rather than looping on an empty read, which is how a script that lost its terminal spins forever.
 *
 * A question can quote what a wiki sent, a title or a summary, so its control characters are written as
 * visible escapes, as [displayable] writes them; its line breaks and tabs are kept.
 */
public class TerminalPrompt(
    private val output: (String) -> Unit = ::print,
    private val input: suspend () -> String? = ::readInputLine,
) : Prompt {

    override val isInteractive: Boolean
        get() = true

    override suspend fun confirm(question: String, default: Boolean): Boolean {
        val hint = if (default) "[Y/n]" else "[y/N]"
        output("${displayable(question, multiline = true)} $hint ")

        val typed = input() ?: return default
        return when (typed.trim().lowercase()) {
            "" -> default
            "y",
            "yes" -> true
            "n",
            "no" -> false
            else -> confirm(question, default)
        }
    }

    override suspend fun choose(question: String, choices: List<Choice<String>>): String {
        require(choices.isNotEmpty()) { "a choice needs something to choose between" }

        val keys = choices.joinToString(", ") { "${it.key} = ${it.label}" }
        output("${displayable(question, multiline = true)} (${displayable(keys)}) ")

        val typed = input() ?: return choices.first().value
        val key = typed.trim().lowercase()

        val chosen =
            choices.firstOrNull { it.key.lowercaseChar().toString() == key }
                ?: return choose(question, choices)
        return chosen.value
    }

    override suspend fun text(question: String, default: String): String {
        val hint = if (default.isEmpty()) "" else " [$default]"
        output("${displayable(question, multiline = true)}${displayable(hint)} ")

        val typed = input() ?: return default
        return typed.trim().ifEmpty { default }
    }
}

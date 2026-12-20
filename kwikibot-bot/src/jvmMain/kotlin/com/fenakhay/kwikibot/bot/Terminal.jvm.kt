package com.fenakhay.kwikibot.bot

import java.util.concurrent.TimeUnit

/**
 * The columns in what [ask] answers to the command that reports the terminal's size, `mode con` when
 * [windows] and `stty size` otherwise, or `null` when it cannot be asked or gives none.
 */
internal fun columnsAsked(windows: Boolean, ask: (List<String>) -> String): Int? = runCatching {
    if (windows) columnsFromModeCon(ask(MODE_CON)) else columnsFrom(ask(STTY_SIZE))
}
    .getOrNull()

/** What [command] prints, given [STTY_TIMEOUT_SECONDS] to end. */
@NotCoverable("starts a process that asks the real terminal for its size")
internal fun answerTo(command: List<String>): String {
    val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val answer = process.inputStream.bufferedReader().readText()
    if (!process.waitFor(STTY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) process.destroy()
    return answer
}

/** The columns in what `stty size` answered, its rows and then its columns, or `null` if it gave none. */
internal fun columnsFrom(sttySize: String): Int? =
    sttySize.trim().split(' ').getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }

/**
 * The columns in what `mode con` answered: the second figure, after the lines, since the labels are in the
 * system's language.
 */
internal fun columnsFromModeCon(modeCon: String): Int? =
    Regex("\\d+").findAll(modeCon).elementAtOrNull(1)?.let { it.value.toIntOrNull() }?.takeIf { it > 0 }

private val MODE_CON = listOf("cmd", "/c", "mode con")

private val STTY_SIZE = listOf("sh", "-c", "stty size < /dev/tty")

private const val STTY_TIMEOUT_SECONDS = 2L

package com.fenakhay.kwikibot.bot

import java.io.Console
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.buffered

internal actual fun homeDirectory(): String? = System.getProperty("user.home")

internal actual fun standardError(): Sink = System.err.asSink().buffered()

/** Read on a thread kept for blocking, so that coroutines sharing the caller's thread go on meanwhile. */
internal actual suspend fun readInputLine(): String? = withContext(Dispatchers.IO) { readlnOrNull() }

/**
 * Whether the process has a console that is a terminal. The JDK says this of standard input and output, not
 * of standard error alone, so a run whose standard error alone is redirected is taken for one at a terminal.
 */
internal actual fun standardErrorIsTerminal(): Boolean {
    val console = System.console() ?: return false
    return runCatching { Console::class.java.getMethod("isTerminal").invoke(console) as Boolean }
        .getOrDefault(true)
}

/**
 * The width the controlling terminal reports, which the JDK has no way of its own to ask: `stty size`, or on
 * Windows `mode con`.
 */
internal actual fun terminalColumns(): Int? = runCatching {
    val command = if (windows) listOf("cmd", "/c", "mode con") else listOf("sh", "-c", "stty size < /dev/tty")
    val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val answer = process.inputStream.bufferedReader().readText()
    if (!process.waitFor(STTY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) process.destroy()
    if (windows) columnsFromModeCon(answer) else columnsFrom(answer)
}
    .getOrNull()

/** The columns in what `stty size` answered, its rows and then its columns, or `null` if it gave none. */
internal fun columnsFrom(sttySize: String): Int? =
    sttySize.trim().split(' ').getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }

/**
 * The columns in what `mode con` answered: the second figure, after the lines, since the labels are in the
 * system's language.
 */
internal fun columnsFromModeCon(modeCon: String): Int? =
    Regex("\\d+").findAll(modeCon).elementAtOrNull(1)?.value?.toIntOrNull()?.takeIf { it > 0 }

internal actual fun terminalDrawsUnicode(): Boolean = !windows || System.getenv("WT_SESSION") != null

private val windows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows")

private const val STTY_TIMEOUT_SECONDS = 2L

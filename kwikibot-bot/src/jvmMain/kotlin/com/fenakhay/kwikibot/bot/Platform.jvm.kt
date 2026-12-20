package com.fenakhay.kwikibot.bot

import java.io.Console
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.buffered

internal actual fun homeDirectory(): String? = System.getProperty("user.home")

internal actual fun standardError(): Sink = System.err.asSink().buffered()

/** Read on a thread kept for blocking, so that coroutines sharing the caller's thread go on meanwhile. */
@NotCoverable("reads the real standard input, which a test does not give")
internal actual suspend fun readInputLine(): String? = withContext(Dispatchers.IO) { readlnOrNull() }

/**
 * Whether the process has a console that is a terminal. The JDK says this of standard input and output, not
 * of standard error alone, so a run whose standard error alone is redirected is taken for one at a terminal.
 */
internal actual fun standardErrorIsTerminal(): Boolean = isTerminal(System.console(), Console::class.java)

/**
 * Whether [console], the process's console as [type] or `null` when it has none, is a terminal: what its
 * `isTerminal` answers, which a JDK before 22 does not have, and then any console is taken for one.
 */
internal fun isTerminal(console: Any?, type: Class<*>): Boolean {
    if (console == null) return false
    return runCatching { type.getMethod("isTerminal").invoke(console) as Boolean }.getOrDefault(true)
}

/**
 * The width the controlling terminal reports, which the JDK has no way of its own to ask: `stty size`, or on
 * Windows `mode con`.
 */
internal actual fun terminalColumns(): Int? = columnsAsked(windows, ::answerTo)

internal actual fun terminalDrawsUnicode(): Boolean = drawsUnicode(windows, System.getenv("WT_SESSION"))

/**
 * Whether a terminal draws Unicode's block characters: any but a console on Windows outside Windows Terminal,
 * which says it is there by setting `WT_SESSION`, [session].
 */
internal fun drawsUnicode(windows: Boolean, session: String?): Boolean = !windows || session != null

/** Whether [osName], the JDK's `os.name`, names a Windows. */
internal fun isWindows(osName: String): Boolean = osName.startsWith("Windows")

private val windows: Boolean = isWindows(System.getProperty("os.name"))

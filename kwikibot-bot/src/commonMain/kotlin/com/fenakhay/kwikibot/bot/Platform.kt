package com.fenakhay.kwikibot.bot

import kotlinx.io.Sink

/** The user's home directory, or `null` where the platform does not say. */
internal expect fun homeDirectory(): String?

/** The process's standard error, written as text arrives and flushed on request. */
internal expect fun standardError(): Sink

/** The next line typed on standard input, or `null` once input has ended or there is none to read. */
internal expect suspend fun readInputLine(): String?

/** Whether standard error is a terminal a person watches, rather than a file or a pipe. */
internal expect fun standardErrorIsTerminal(): Boolean

/** How many columns wide the terminal is, or `null` where the platform cannot tell. */
internal expect fun terminalColumns(): Int?

/**
 * Whether the terminal draws Unicode's block characters, which a console on Windows outside Windows Terminal
 * may not.
 */
internal expect fun terminalDrawsUnicode(): Boolean

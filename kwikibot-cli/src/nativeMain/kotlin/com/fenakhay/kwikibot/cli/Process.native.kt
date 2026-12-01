package com.fenakhay.kwikibot.cli

import kotlin.experimental.ExperimentalNativeApi
import platform.posix.system

/**
 * Runs [command] through the system shell, each word quoted for it: `sh` on Linux and macOS, `cmd` on
 * Windows, where `kotlin` is a batch file only `cmd` can start.
 */
@OptIn(ExperimentalNativeApi::class)
internal actual fun runProcess(command: List<String>): Int {
    val windows = Platform.osFamily == OsFamily.WINDOWS
    val line = command.joinToString(" ") { if (windows) cmdWord(it) else shellWord(it) }
    val status = system(if (windows) "\"$line\"" else line)
    return if (windows) status else (status shr EXIT_SHIFT) and EXIT_MASK
}

/** [word] in double quotes for `cmd`, with its own quotes doubled. */
private fun cmdWord(word: String): String = "\"" + word.replace("\"", "\"\"") + "\""

private const val EXIT_SHIFT = 8
private const val EXIT_MASK = 0xFF

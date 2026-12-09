package com.fenakhay.kwikibot.bot

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.STDERR_FILENO
import platform.posix.TIOCGWINSZ
import platform.posix.ioctl
import platform.posix.isatty
import platform.posix.winsize

internal actual fun standardErrorIsTerminal(): Boolean = isatty(STDERR_FILENO) == 1

@OptIn(ExperimentalForeignApi::class)
internal actual fun terminalColumns(): Int? = memScoped {
    val size = alloc<winsize>()
    if (ioctl(STDERR_FILENO, TIOCGWINSZ.convert(), size.ptr) != 0) return@memScoped null
    size.ws_col.toInt().takeIf { it > 0 }
}

internal actual fun terminalDrawsUnicode(): Boolean = true

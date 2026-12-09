package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.net.environmentVariable
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.windows.CONSOLE_SCREEN_BUFFER_INFO
import platform.windows.DWORDVar
import platform.windows.GetConsoleMode
import platform.windows.GetConsoleScreenBufferInfo
import platform.windows.GetStdHandle
import platform.windows.STD_ERROR_HANDLE

@OptIn(ExperimentalForeignApi::class)
internal actual fun standardErrorIsTerminal(): Boolean = memScoped {
    val mode = alloc<DWORDVar>()
    GetConsoleMode(GetStdHandle(STD_ERROR_HANDLE), mode.ptr) != 0
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun terminalColumns(): Int? = memScoped {
    val info = alloc<CONSOLE_SCREEN_BUFFER_INFO>()
    if (GetConsoleScreenBufferInfo(GetStdHandle(STD_ERROR_HANDLE), info.ptr) == 0) return@memScoped null
    (info.srWindow.Right - info.srWindow.Left + 1).takeIf { it > 0 }
}

internal actual fun terminalDrawsUnicode(): Boolean = environmentVariable("WT_SESSION") != null

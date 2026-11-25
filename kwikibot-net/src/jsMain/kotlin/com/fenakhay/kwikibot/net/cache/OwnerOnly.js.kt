package com.fenakhay.kwikibot.net.cache

import kotlinx.io.files.Path

internal actual fun ownerOnly(path: Path, directory: Boolean) {
    if (!onNode()) return
    val fs: dynamic = js("require('fs')")
    val mode = if (directory) OWNER_DIRECTORY_MODE else OWNER_FILE_MODE
    val _ = runCatching { fs.chmodSync(path.toString(), mode) }
}

private fun onNode(): Boolean = js("typeof process !== 'undefined' && typeof require === 'function'")

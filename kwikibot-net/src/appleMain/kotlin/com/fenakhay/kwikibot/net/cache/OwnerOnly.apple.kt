package com.fenakhay.kwikibot.net.cache

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import kotlinx.io.files.Path
import platform.posix.chmod

@OptIn(ExperimentalForeignApi::class)
internal actual fun ownerOnly(path: Path, directory: Boolean) {
    val _ = chmod(path.toString(), (if (directory) OWNER_DIRECTORY_MODE else OWNER_FILE_MODE).convert())
}

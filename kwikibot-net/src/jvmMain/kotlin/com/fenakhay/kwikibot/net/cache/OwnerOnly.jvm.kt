package com.fenakhay.kwikibot.net.cache

import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.io.files.Path

internal actual fun ownerOnly(path: Path, directory: Boolean) {
    val permissions = PosixFilePermissions.fromString(if (directory) "rwx------" else "rw-------")
    val _ = runCatching { Files.setPosixFilePermissions(Paths.get(path.toString()), permissions) }
}

package com.fenakhay.kwikibot.client.model.dump

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Paths
import kotlinx.io.files.Path

internal actual fun createNew(path: Path): Boolean =
    try {
        Files.createFile(Paths.get(path.toString()))
        true
    } catch (_: FileAlreadyExistsException) {
        false
    }

internal actual fun freeBytes(path: Path): Long? =
    existingAncestor(path)?.let { File(it.toString()).usableSpace }?.takeIf { it > 0 }

package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.NotCoverable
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

internal actual fun freeBytes(path: Path): Long? {
    val existing = existingAncestor(path) ?: return null
    return usableSpace(existing)
}

/** What the JDK says is free on the disk [path] is on, or `null` when it says nothing is. */
@NotCoverable("only a disk the JDK cannot ask about reports no usable space")
private fun usableSpace(path: Path): Long? = File(path.toString()).usableSpace.takeIf { it > 0 }

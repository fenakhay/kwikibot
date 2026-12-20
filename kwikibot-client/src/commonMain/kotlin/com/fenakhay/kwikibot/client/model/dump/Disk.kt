package com.fenakhay.kwikibot.client.model.dump

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * Creates an empty file at [path] only when there is none, in one step that two processes cannot both win,
 * and says whether it did. This is what a lock between processes is built on.
 *
 * @throws kotlinx.io.IOException when the file cannot be created for another reason than being there already.
 */
internal expect fun createNew(path: Path): Boolean

/**
 * How many bytes can still be written to the disk [path] is on, or `null` when the platform cannot say.
 * [path] need not exist yet: the nearest directory above it that does is asked.
 */
internal expect fun freeBytes(path: Path): Long?

/** The nearest of [path] and the directories above it that exists, for asking about the disk it is on. */
internal fun existingAncestor(path: Path): Path? =
    generateSequence(path) { it.parent }.firstOrNull { SystemFileSystem.exists(it) }

/** Whether [path] lies under [directory], with the separator of whichever system wrote them. */
internal fun isUnder(path: String, directory: String): Boolean =
    path.startsWith("$directory/") || path.startsWith("$directory\\")

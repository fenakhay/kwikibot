package com.fenakhay.kwikibot.client.model.dump

import kotlinx.coroutines.delay
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.readString
import kotlinx.io.writeString
import org.kotlincrypto.core.digest.Digest

/** Feeds the bytes of the file at [path] to [digest], streamed from disk however large the file is. */
internal fun hashFile(path: Path, digest: Digest) {
    val buffer = ByteArray(HASH_CHUNK)
    openDumpFile(path).buffered().use { source ->
        while (true) {
            val read = source.readAtMostTo(buffer, 0, buffer.size)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
}

/** The length of the file at [path], or `null` when there is no file there. */
internal fun sizeOf(path: Path): Long? =
    SystemFileSystem.metadataOrNull(path)?.let { if (it.isRegularFile) it.size else null }

/** The text of the small file at [path], or `null` when there is none. */
internal fun readSmall(path: Path): String? =
    if (sizeOf(path) == null) null else SystemFileSystem.source(path).buffered().use { it.readString() }

/** The bytes of the small file at [path]. */
internal fun readBytes(path: Path): ByteArray =
    SystemFileSystem.source(path).buffered().use { it.readByteArray() }

/**
 * Writes [text] to [path] whole or not at all: to a file beside it first, then moved into its place, so a
 * reader never sees half of it. A move refused because another process has the file open, which only Windows
 * does, is tried again a few times.
 */
internal suspend fun writeWhole(path: Path, text: String) {
    val temporary = Path(path.parent!!, ".${path.name}.new")
    SystemFileSystem.sink(temporary).buffered().use { it.writeString(text) }
    var attempt = 0
    while (true) {
        try {
            SystemFileSystem.atomicMove(temporary, path)
            return
        } catch (e: IOException) {
            if (++attempt >= MOVE_TRIES) {
                SystemFileSystem.delete(temporary, mustExist = false)
                throw e
            }
            delay(MOVE_PAUSE_MS * attempt)
        }
    }
}

/** How much of a file is hashed at a time. */
private const val HASH_CHUNK = 1024 * 1024

/** How often a refused move is tried before it fails. */
private const val MOVE_TRIES = 5

/** How long to wait before trying a refused move again, times the attempt. */
private const val MOVE_PAUSE_MS = 200L

package com.fenakhay.kwikibot.client.model.dump

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.FILE
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread

internal actual fun platformRandomAccess(path: Path): RandomAccessDump = NativeFileDump(path)

/** Moves [file] to [position] from its start, saying whether it could. */
@OptIn(ExperimentalForeignApi::class)
internal expect fun seekTo(file: CPointer<FILE>, position: Long): Boolean

/**
 * A file read at a position by opening it for each read, so that reads on several threads share nothing. A
 * multistream dump's streams are hundreds of kilobytes, which makes the opening cheap beside the reading.
 */
@OptIn(ExperimentalForeignApi::class)
private class NativeFileDump(private val path: Path) : RandomAccessDump {
    override val size: Long =
        SystemFileSystem.metadataOrNull(path)?.size ?: throw IOException("failed to read the size of $path")

    override fun readFully(position: Long, into: ByteArray, count: Int) {
        val file = fopen(path.toString(), "rb") ?: throw IOException("failed to open $path")
        try {
            if (!seekTo(file, position)) throw IOException("failed to seek in $path")
            var filled = 0
            into.usePinned { pinned ->
                while (filled < count) {
                    val read =
                        fread(pinned.addressOf(filled), 1.convert(), (count - filled).convert(), file).toInt()
                    if (read <= 0) truncated("a stream of the dump")
                    filled += read
                }
            }
        } finally {
            fclose(file)
        }
    }

    override fun close() = Unit
}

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
import platform.posix.ferror
import platform.posix.fopen
import platform.posix.fread

/**
 * The file at [path], read with `fread` straight into the array its bytes are wanted in. A file `fopen`
 * cannot open is opened by kotlinx-io instead, which says why as it says it for every other file read.
 */
@OptIn(ExperimentalForeignApi::class)
internal actual fun openDumpBytes(path: Path): ByteInput {
    val file = fopen(path.toString(), "rb") ?: return SourceBytes(SystemFileSystem.source(path))
    return FileBytes(file, path)
}

@OptIn(ExperimentalForeignApi::class)
private class FileBytes(private val file: CPointer<FILE>, private val path: Path) : ByteInput {
    private var closed = false

    override fun read(into: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        var filled = 0
        into.usePinned { pinned ->
            while (filled < length) {
                val count =
                    fread(pinned.addressOf(offset + filled), 1.convert(), (length - filled).convert(), file)
                        .toInt()
                if (count <= 0) {
                    if (ferror(file) != 0) throw IOException("failed to read $path")
                    break
                }
                filled += count
            }
        }
        return filled
    }

    override fun close() {
        if (closed) return
        closed = true
        fclose(file)
    }
}

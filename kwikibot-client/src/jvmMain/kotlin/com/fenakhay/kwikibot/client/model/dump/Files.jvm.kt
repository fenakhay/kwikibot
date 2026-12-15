package com.fenakhay.kwikibot.client.model.dump

import java.io.FileInputStream
import java.io.InputStream
import kotlinx.io.files.Path

internal actual fun openDumpBytes(path: Path): ByteInput = StreamBytes(FileInputStream(path.toString()))

/** A stream's bytes, read straight into the array they are wanted in. */
internal class StreamBytes(private val stream: InputStream) : ByteInput {
    override fun read(into: ByteArray, offset: Int, length: Int): Int {
        var filled = 0
        while (filled < length) {
            val count = stream.read(into, offset + filled, length - filled)
            if (count < 0) break
            filled += count
        }
        return filled
    }

    override fun close() = stream.close()
}

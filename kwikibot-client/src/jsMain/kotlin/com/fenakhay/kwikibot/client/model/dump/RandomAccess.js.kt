@file:Suppress("TooGenericExceptionCaught")

package com.fenakhay.kwikibot.client.model.dump

import kotlinx.io.IOException
import kotlinx.io.files.Path

internal actual fun platformRandomAccess(path: Path): RandomAccessDump {
    val fs = nodeModule("fs") ?: throw IOException("files can only be read at a position on Node")
    return NodeFileDump(fs, path.toString())
}

/** A file read at a position through Node's `fs`, on the one thread JavaScript has. */
private class NodeFileDump(private val fs: dynamic, private val path: String) : RandomAccessDump {
    private val descriptor: dynamic =
        try {
            fs.openSync(path, "r")
        } catch (e: Throwable) {
            throw IOException("failed to open $path", e)
        }

    override val size: Long = (fs.fstatSync(descriptor).size as Number).toLong()

    override fun readFully(position: Long, into: ByteArray, count: Int) {
        var filled = 0
        while (filled < count) {
            val read =
                try {
                    fs.readSync(descriptor, into, filled, count - filled, (position + filled).toDouble())
                        as Int
                } catch (e: Throwable) {
                    throw IOException("failed to read $path", e)
                }
            if (read <= 0) truncated("a stream of the dump")
            filled += read
        }
    }

    override fun close() {
        fs.closeSync(descriptor)
    }
}

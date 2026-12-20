package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.NotCoverable
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import kotlinx.io.files.Path

internal actual fun platformRandomAccess(path: Path): RandomAccessDump =
    FileChannelDump(FileChannel.open(java.nio.file.Path.of(path.toString()), StandardOpenOption.READ))

/** A file read through a channel, whose reads at a position may run on several threads at once. */
private class FileChannelDump(private val channel: FileChannel) : RandomAccessDump {
    override val size: Long = channel.size()

    override fun readFully(position: Long, into: ByteArray, count: Int) {
        val buffer = ByteBuffer.wrap(into, 0, count)
        while (buffer.hasRemaining()) readSome(buffer, position)
    }

    /** Reads what the file has into [buffer] from where [buffer] stands past [position]. */
    @NotCoverable("only a file that shrinks while it is read ends before a stream its index checked it holds")
    private fun readSome(buffer: ByteBuffer, position: Long) {
        if (channel.read(buffer, position + buffer.position()) < 0) truncated("a stream of the dump")
    }

    override fun close() = channel.close()
}

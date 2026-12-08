package com.fenakhay.kwikibot.client.model.dump

import kotlinx.io.files.FileNotFoundException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** A file read at any position, as the streams of a multistream dump are. */
internal interface RandomAccessDump : AutoCloseable {
    /** The file's length in bytes. */
    val size: Long

    /**
     * Fills the first [count] bytes of [into] from [position]. Safe to call from several threads at once.
     *
     * @throws DumpFormatException if the file ends first.
     */
    fun readFully(position: Long, into: ByteArray, count: Int)
}

/** The file at [path], to read at any position. */
internal fun openRandomAccess(path: Path): RandomAccessDump {
    if (!SystemFileSystem.exists(path)) throw FileNotFoundException("no such file: $path")
    return platformRandomAccess(path)
}

/** The platform's way of reading [path] at any position. */
internal expect fun platformRandomAccess(path: Path): RandomAccessDump

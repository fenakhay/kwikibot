package com.fenakhay.kwikibot.client.model.dump

import kotlin.native.concurrent.ThreadLocal
import kotlinx.io.RawSource
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * UTF-8 decoded by [decodeWellFormedUtf8] into an array each thread keeps, then copied into the string.
 * Kotlin/Native's own decoder checks each character in its runtime before it converts, which took a quarter
 * of a dump's reading; it still decides what to put in place of malformed bytes, so the text read is the
 * same.
 */
internal actual fun decodeUtf8(bytes: ByteArray, start: Int, end: Int): String {
    val chars = DecodingArray.sized(end - start)
    val written = decodeWellFormedUtf8(bytes, start, end, chars)
    return if (written < 0) bytes.decodeToString(start, end) else chars.concatToString(0, written)
}

/**
 * The array a thread decodes into, kept between pages and grown to the longest text it has decoded up to
 * [KEPT] characters. A longer text, which few pages have, is decoded into an array of its own, so that one
 * enormous page does not hold its size on every thread for good.
 */
@ThreadLocal
private object DecodingArray {
    private const val KEPT = 1 shl 20
    private var chars = CharArray(1 shl 16)

    fun sized(length: Int): CharArray {
        if (length > KEPT) return CharArray(length)
        if (chars.size < length) chars = CharArray(minOf(KEPT, maxOf(length, chars.size * 2)))
        return chars
    }
}

internal actual fun platformBlockDecoders(workers: Int): BlockDecoders? = null

internal actual fun openDumpFile(path: Path): RawSource = SystemFileSystem.source(path)

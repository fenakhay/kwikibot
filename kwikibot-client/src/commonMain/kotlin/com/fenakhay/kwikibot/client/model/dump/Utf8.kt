@file:Suppress("MagicNumber", "CyclomaticComplexMethod", "ReturnCount", "LongMethod", "ComplexCondition")

package com.fenakhay.kwikibot.client.model.dump

/**
 * The well-formed UTF-8 between [start] and [end] as UTF-16, written into [chars] from its start, or -1 if
 * the bytes are not well-formed UTF-8 as the Unicode standard's table of well-formed byte sequences defines
 * it. [chars] has to hold `end - start` characters, which is the most the bytes can make.
 *
 * Well-formed UTF-8 has one decoding only, so this gives what any decoder gives for it; for anything else it
 * gives up, so that the platform's decoder decides how to replace what is malformed.
 */
internal fun decodeWellFormedUtf8(bytes: ByteArray, start: Int, end: Int, chars: CharArray): Int {
    var read = start
    var written = 0
    while (read < end) {
        val lead = bytes[read].toInt()
        if (lead >= 0) {
            chars[written] = lead.toChar()
            written += 1
            read += 1
            continue
        }
        val first = lead and 0xFF
        when {
            first < 0xC2 -> return -1
            first < 0xE0 -> {
                if (read + 1 >= end) return -1
                val second = bytes[read + 1].toInt() and 0xFF
                if (second and 0xC0 != 0x80) return -1
                chars[written] = (((first and 0x1F) shl 6) or (second and 0x3F)).toChar()
                written += 1
                read += 2
            }
            first < 0xF0 -> {
                if (read + 2 >= end) return -1
                val second = bytes[read + 1].toInt() and 0xFF
                val third = bytes[read + 2].toInt() and 0xFF
                val low =
                    when (first) {
                        0xE0 -> 0xA0
                        else -> 0x80
                    }
                val high =
                    when (first) {
                        0xED -> 0x9F
                        else -> 0xBF
                    }
                if (second < low || second > high || third and 0xC0 != 0x80) return -1
                chars[written] =
                    (((first and 0x0F) shl 12) or ((second and 0x3F) shl 6) or (third and 0x3F)).toChar()
                written += 1
                read += 3
            }
            first <= 0xF4 -> {
                if (read + 3 >= end) return -1
                val second = bytes[read + 1].toInt() and 0xFF
                val third = bytes[read + 2].toInt() and 0xFF
                val fourth = bytes[read + 3].toInt() and 0xFF
                val low =
                    when (first) {
                        0xF0 -> 0x90
                        else -> 0x80
                    }
                val high =
                    when (first) {
                        0xF4 -> 0x8F
                        else -> 0xBF
                    }
                if (second < low || second > high || third and 0xC0 != 0x80 || fourth and 0xC0 != 0x80) {
                    return -1
                }
                val point =
                    ((first and 0x07) shl 18) or
                        ((second and 0x3F) shl 12) or
                        ((third and 0x3F) shl 6) or
                        (fourth and 0x3F)
                val offset = point - 0x10000
                chars[written] = (0xD800 + (offset shr 10)).toChar()
                chars[written + 1] = (0xDC00 + (offset and 0x3FF)).toChar()
                written += 2
                read += 4
            }
            else -> return -1
        }
    }
    return written
}

package com.fenakhay.kwikibot.client.model.dump

import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/** Bits written as bzip2 packs them: from the high bit of each byte down. */
class MsbBitWriter {
    private val out = Buffer()
    private var current = 0
    private var used = 0

    /** How many bits have been written. */
    val bitCount: Long
        get() = out.size * 8 + used

    /** The low [count] bits of [value], highest first. */
    fun put(value: Long, count: Int) {
        for (bit in count - 1 downTo 0) push((value ushr bit and 1L).toInt())
    }

    /** The bits [bits] spells in `0` and `1`. */
    fun put(bits: String) {
        for (bit in bits) push(bit - '0')
    }

    private fun push(bit: Int) {
        current = current shl 1 or bit
        if (++used == 8) {
            out.writeByte(current.toByte())
            current = 0
            used = 0
        }
    }

    /** What was written, its last byte filled out with ones when [ones] says so and zeros otherwise. */
    fun bytes(ones: Boolean = false): ByteArray {
        val whole = out.copy().readByteArray()
        if (used == 0) return whole
        val rest = 8 - used
        val last = current shl rest or if (ones) (1 shl rest) - 1 else 0
        return whole + last.toByte()
    }
}

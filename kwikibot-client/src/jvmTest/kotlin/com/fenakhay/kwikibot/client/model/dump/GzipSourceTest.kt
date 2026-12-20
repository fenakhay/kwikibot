package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.GZIPOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import kotlinx.io.write

/**
 * The common gzip reader on what the JDK's deflater writes at every level, cut anywhere, and on blocks put
 * together by hand to break each rule of the format.
 */
class GzipSourceTest {

    /** Letters in which each is half as likely as the one before, so the rarest get codes past ten bits. */
    private fun skewed(size: Int): ByteArray {
        val random = Random(20261113)
        return ByteArray(size) {
            var letter = 0
            while (letter < 20 && random.nextBoolean()) letter++
            ('a'.code + letter).toByte()
        }
    }

    /** Mostly one letter, and now and then one of two hundred others, each rare enough for a long code. */
    private fun rare(size: Int): ByteArray {
        val random = Random(7)
        return ByteArray(size) {
            if (random.nextInt(10) > 0) 'a'.code.toByte() else (32 + random.nextInt(200)).toByte()
        }
    }

    /** A window's worth less one of a letter, and then another letter, which fills the window by itself. */
    private val windowThenLiteral = ("a".repeat(32_767) + "b" + "c".repeat(100)).encodeToByteArray()

    private val repetitive =
        "the quick brown fox jumps over the lazy dog\n".repeat(12_000).encodeToByteArray()

    private fun gzip(bytes: ByteArray, level: Int = Deflater.BEST_COMPRESSION): ByteArray {
        val out = ByteArrayOutputStream()
        object : GZIPOutputStream(out) {
                init {
                    def.setLevel(level)
                }
            }
            .use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun gunzip(bytes: ByteArray): ByteArray =
        GzipSource(Buffer().apply { write(bytes) }).buffered().use { it.readByteArray() }

    @Test
    fun `what the JDK compresses at any level reads back as it was`() {
        val inputs =
            listOf(skewed(300_000), repetitive, ByteArray(0), skewed(100_000) + repetitive, windowThenLiteral)

        for (input in inputs) {
            for (level in listOf(Deflater.NO_COMPRESSION, Deflater.BEST_SPEED, Deflater.BEST_COMPRESSION)) {
                gunzip(gzip(input, level)).contentEquals(input) shouldBe true
            }
        }
    }

    @Test
    fun `a stream cut anywhere is refused and never read as shorter data`() {
        val whole = gzip(rare(20_000))

        for (cut in 10 until whole.size) {
            assertFailsWith<DumpFormatException> { gunzip(whole.copyOf(cut)) }
        }
    }

    @Test
    fun `a stream whose second byte is not gzip's is not gzip`() {
        assertFailsWith<DumpFormatException> { gunzip(byteArrayOf(0x1F, 0, 8, 0, 0, 0, 0, 0, 0, 0)) }
            .message shouldBe "this is not a gzip stream"
    }

    @Test
    fun `a dynamic block defining more codes than deflate has is refused`() {
        for ([literals, distances] in listOf(30 to 0, 0 to 30)) {
            val block =
                Bits().apply {
                    put(1, 1)
                    put(2, 2)
                    put(literals, 5)
                    put(distances, 5)
                    put(0, 4)
                }

            refused(block) shouldBe "a gzip block defines too many codes"
        }
    }

    @Test
    fun `a dynamic block repeating a length before giving one is refused`() {
        val block = dynamicHeader(repeatLength = 1, zero = 1).apply { put(1, 1) }

        refused(block) shouldBe "a gzip block repeats a length before any was given"
    }

    @Test
    fun `a dynamic block with no code to end it is refused`() {
        val block =
            dynamicHeader(zero = 1, zeros = 1).apply {
                put(1, 1)
                put(127, 7)
                put(1, 1)
                put(109, 7)
            }

        refused(block) shouldBe "a gzip block has no way to end"
    }

    @Test
    fun `a fixed block naming a length or a distance code deflate has not is refused`() {
        val length = fixedHeader().apply { putCode(0b11000110, 8) }
        val distance =
            fixedHeader().apply {
                putCode(0b0000001, 7)
                putCode(30, 5)
            }

        refused(length) shouldBe "a gzip length code is out of range"
        refused(distance) shouldBe "a gzip code is not one the block defines"
    }

    private fun refused(block: Bits): String? =
        assertFailsWith<DumpFormatException> { gunzip(HEADER + block.bytes() + ByteArray(8)) }.message

    private fun fixedHeader() =
        Bits().apply {
            put(1, 1)
            put(1, 2)
        }

    /**
     * The start of a final dynamic block of 257 literal and length codes and one distance code, whose code
     * length codes give the lengths [repeatLength] to code 16, which repeats the last length, and [zero] to
     * the length zero and [zeros] to code 18, which repeats zeros.
     */
    private fun dynamicHeader(repeatLength: Int = 0, zero: Int = 0, zeros: Int = 0) =
        Bits().apply {
            put(1, 1)
            put(2, 2)
            put(0, 5)
            put(0, 5)
            put(0, 4)
            put(repeatLength, 3)
            put(0, 3)
            put(zeros, 3)
            put(zero, 3)
        }

    /** Bits written as deflate packs them: from the low bit of each byte up. */
    private class Bits {
        private val out = ByteArrayOutputStream()
        private var current = 0
        private var used = 0

        fun put(value: Int, count: Int) {
            for (bit in 0 until count) push(value ushr bit and 1)
        }

        /** A Huffman code, which deflate writes from its high bit down. */
        fun putCode(code: Int, length: Int) {
            for (bit in length - 1 downTo 0) push(code ushr bit and 1)
        }

        private fun push(bit: Int) {
            current = current or (bit shl used)
            if (++used == 8) {
                out.write(current)
                current = 0
                used = 0
            }
        }

        fun bytes(): ByteArray =
            out.toByteArray() + if (used > 0) byteArrayOf(current.toByte()) else byteArrayOf()
    }

    private companion object {
        val HEADER = byteArrayOf(0x1F, 0x8B.toByte(), 8, 0, 0, 0, 0, 0, 0, 0xFF.toByte())
    }
}

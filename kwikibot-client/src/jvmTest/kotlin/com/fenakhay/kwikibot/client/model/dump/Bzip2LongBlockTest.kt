package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import kotlinx.io.write

/**
 * A block whose code lengths step up and down for longer than the whole of any block bzip2 writes, in a file
 * that goes on past it. Run on the JVM alone: elsewhere the millions of bits take too long to read.
 */
class Bzip2LongBlockTest {

    /** The stream's header and its one block up to where the first code length starts stepping. */
    private val start =
        MsbBitWriter().apply {
            put("BZh9".encodeToByteArray().fold(0L) { bits, byte -> bits shl 8 or byte.toLong() }, 32)
            put(BLOCK_MAGIC, 48)
            put(0, 32)
            put(0, 1)
            put(0, 24)
            put(0x0200, 16)
            put(0x4000, 16)
            put(2, 3)
            var selectors = 1
            while ((bitCount + 15 + selectors + 5) % 8 != 0L) selectors++
            put(selectors.toLong(), 15)
            repeat(selectors) { put("0") }
            put(10, 5)
        }

    /** Steps up and down, `10` and `11` over and over, for more than any block holds. */
    private val steps = ByteArray(MAX_SEGMENT + (1 shl 19)) { 0xBB.toByte() }

    private val end =
        MsbBitWriter()
            .apply {
                put(END_MAGIC, 48)
                put(0, 32)
            }
            .bytes()

    private val refusal = "a bzip2 block is longer than any block bzip2 can write"

    @Test
    fun `a block that runs on past the most any block can take is refused though the file goes on`() {
        val file = start.bytes() + steps + steps

        val refused =
            assertFailsWith<DumpFormatException> {
                Bzip2Source(Buffer().apply { write(file) }).buffered().use { it.readByteArray() }
            }

        refused.message shouldBe refusal
    }

    @Test
    fun `a block too long to decode ahead is refused the same when the chain decodes it`() = runTest {
        val file = start.bytes() + steps + end
        val scanner = BlockScanner()
        val stretches = mutableListOf<BlockStretch>()
        var position = 0
        while (position < file.size) {
            val length = minOf(PIECE, file.size - position)
            val piece = file.copyOfRange(position, position + length)
            val ranges = scanner.feed(piece, length, position + length == file.size)
            position += length
            for (index in ranges.starts.indices) {
                val at = ranges.starts[index]
                stretches +=
                    BlockStretch(
                        ranges.bytes,
                        at,
                        ranges.ends[index],
                        ranges.base + at,
                        ranges.kinds[index],
                        null,
                        false,
                    )
            }
        }
        val next = stretches.iterator()

        val refused =
            assertFailsWith<DumpFormatException> {
                BlockChain { if (next.hasNext()) next.next() else null }.follow { _, _ -> }
            }

        refused.message shouldBe refusal
    }
}

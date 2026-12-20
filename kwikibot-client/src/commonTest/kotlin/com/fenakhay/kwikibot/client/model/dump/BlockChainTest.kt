package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpFixtures
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import kotlinx.io.write

/** The chain following a file whose blocks nobody decoded ahead of it, so that it decodes each itself. */
class BlockChainTest {

    private fun sequential(bytes: ByteArray): Result<ByteArray> = runCatching {
        Bzip2Source(Buffer().apply { write(bytes) }).buffered().use { it.readByteArray() }
    }

    private suspend fun chained(bytes: ByteArray, pieceSize: Int): Result<ByteArray> {
        val scanner = BlockScanner()
        val stretches = mutableListOf<BlockStretch>()
        var position = 0
        while (true) {
            val length = minOf(pieceSize, bytes.size - position)
            val ranges =
                scanner.feed(
                    bytes.copyOfRange(position, position + length),
                    length,
                    position + length == bytes.size,
                )
            position += length
            for (index in ranges.starts.indices) {
                val start = ranges.starts[index]
                stretches +=
                    BlockStretch(
                        ranges.bytes,
                        start,
                        ranges.ends[index],
                        ranges.base + start,
                        ranges.kinds[index],
                        null,
                        ranges.gaveUp && index == ranges.starts.lastIndex,
                    )
            }
            if (position == bytes.size || ranges.gaveUp) break
        }
        val next = stretches.iterator()
        val out = Buffer()
        return runCatching {
            BlockChain { if (next.hasNext()) next.next() else null }
                .follow { piece, count -> out.write(piece, 0, count) }
            out.readByteArray()
        }
    }

    private fun Result<ByteArray>.outcome(): Any =
        fold({ it.decodeToString() }, { (it as DumpFormatException).code })

    @Test
    fun `a file cut anywhere gives from blocks decoded in turn what it gives from one thread`() = runTest {
        val bytes = DumpFixtures.bzip2Streams
        for (size in 0 until bytes.size step 3) {
            val cut = bytes.copyOf(size)
            chained(cut, pieceSize = 64).outcome() shouldBe sequential(cut).outcome()
        }
    }

    @Test
    fun `a bit flipped anywhere gives from blocks decoded in turn what it gives from one thread`() = runTest {
        val bytes = DumpFixtures.bzip2Streams
        for (bit in 0L until bytes.size * 8L step 7L) {
            val damaged = bytes.copyOf()
            val at = (bit ushr 3).toInt()
            damaged[at] = (damaged[at].toInt() xor (0x80 ushr (bit and 7).toInt())).toByte()
            chained(damaged, pieceSize = 64).outcome() shouldBe sequential(damaged).outcome()
        }
    }

    @Test
    fun `a stream whose last block ends with the file and no end marker is cut`() = runTest {
        val stream =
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
                while ((bitCount + 15 + selectors + TABLES_BITS + 1) % 8 != 0L) selectors++
                put(selectors.toLong(), 15)
                repeat(selectors) { put("0") }
                repeat(2) { put("00010" + "0" + "0" + "110") }
                put("0")
            }
        val bytes = stream.bytes()

        chained(bytes, pieceSize = 64).outcome() shouldBe DumpFormatException.Code.UNEXPECTED_EOF
        sequential(bytes).outcome() shouldBe DumpFormatException.Code.UNEXPECTED_EOF
    }

    private companion object {
        /** The bits of two tables giving run A and run B two-bit codes and the end a one-bit one. */
        const val TABLES_BITS = 20
    }
}

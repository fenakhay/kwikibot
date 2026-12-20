package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Blocks put together by hand to break each limit a bzip2 block has, and to end in odd places. */
class Bzip2BlockTest {

    /** One byte used: run A, run B and the end, the end taking the one-bit code `0`. */
    private val oneByte = Table(listOf('a'.code), listOf(2, 2, 1))

    /** Two bytes used: run A, run B, the second byte and the end, each with a two-bit code. */
    private val twoBytes = Table(listOf('a'.code, 'b'.code), listOf(2, 2, 2, 2))

    private fun decode(bytes: ByteArray): Bzip2BlockDecoder =
        Bzip2BlockDecoder().apply { decode(MsbBits(bytes, 0, bytes.size)) }

    private fun refused(bytes: ByteArray): DumpFormatException = assertFailsWith { decode(bytes) }

    @Test
    fun `a block that ends at once decodes to nothing`() {
        val block = oneByte.block { put(oneByte.code(2)) }

        decode(block.bytes()).outputLength shouldBe 0
    }

    @Test
    fun `a block whose end is read from past its last byte is cut short`() {
        val block = oneByte.block {}

        refused(block.bytes(ones = true)).code shouldBe DumpFormatException.Code.UNEXPECTED_EOF
    }

    @Test
    fun `a block with no selectors is refused`() {
        val block = oneByte.block(selectors = 0) {}

        refused(block.bytes()).message shouldBe "a bzip2 block has no selectors"
    }

    @Test
    fun `selectors past the most a block can use are read and passed over`() {
        val block = oneByte.block(selectors = 18_003) { put(oneByte.code(2)) }

        decode(block.bytes()).outputLength shouldBe 0
    }

    @Test
    fun `a run that takes a block past its size is refused whether a byte or the end follows it`() {
        val afterBytes = twoBytes.block {
            put(twoBytes.code(2))
            put(twoBytes.code(2))
            run(899_999)
            put(twoBytes.code(3))
        }
        val beforeByte = twoBytes.block {
            run(900_000)
            put(twoBytes.code(2))
        }

        refused(afterBytes.bytes()).message shouldBe "a bzip2 block overflows"
        refused(beforeByte.bytes()).message shouldBe "a bzip2 block overflows"
    }

    /** A run of [length] copies, in the run codes A and B of [twoBytes], lowest digit first. */
    private fun MsbBitWriter.run(length: Int) {
        var left = length
        while (left > 0) {
            if (left % 2 == 1) {
                put(twoBytes.code(0))
                left = (left - 1) / 2
            } else {
                put(twoBytes.code(1))
                left = (left - 2) / 2
            }
        }
    }

    /**
     * The bytes a block uses and the length of the code of each of its symbols, the same in both of its two
     * tables.
     */
    private class Table(val used: List<Int>, val lengths: List<Int>) {

        /**
         * The code of [symbol], as bzip2 assigns codes: shortest first, and by symbol among those as long.
         */
        fun code(symbol: Int): String {
            var code = 0
            var length = 0
            for (next in lengths.indices.sortedWith(compareBy({ lengths[it] }, { it }))) {
                code = code shl (lengths[next] - length)
                length = lengths[next]
                if (next == symbol) return code.toString(2).padStart(length, '0')
                code++
            }
            error("no symbol $symbol")
        }

        /** A block, from past its magic number, with [selectors] selectors and [data] after its tables. */
        fun block(selectors: Int = 1, data: MsbBitWriter.() -> Unit): MsbBitWriter =
            MsbBitWriter().apply {
                put(0, 32)
                put(0, 1)
                put(0, 24)
                val groups = used.map { it / 16 }.toSet()
                put(groups.sumOf { 0x8000L ushr it }, 16)
                for (group in groups.sorted()) {
                    put(used.filter { it / 16 == group }.sumOf { 0x8000L ushr (it % 16) }, 16)
                }
                put(2, 3)
                put(selectors.toLong(), 15)
                repeat(selectors) { put("0") }
                repeat(2) {
                    var length = lengths.first()
                    put(length.toLong(), 5)
                    for (wanted in lengths) {
                        while (length < wanted) {
                            put("10")
                            length++
                        }
                        while (length > wanted) {
                            put("11")
                            length--
                        }
                        put("0")
                    }
                }
                data()
            }
    }
}

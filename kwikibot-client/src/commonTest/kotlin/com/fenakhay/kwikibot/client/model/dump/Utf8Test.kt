package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test

class Utf8Test {

    private fun decoded(bytes: ByteArray, start: Int = 0, end: Int = bytes.size): String? {
        val chars = CharArray(end - start)
        val written = decodeWellFormedUtf8(bytes, start, end, chars)
        return if (written < 0) null else chars.concatToString(0, written)
    }

    @Test
    fun `decodes text in every length of sequence as the platform does`() {
        val text = "plain, café, Ωμέγα, 日本語, 𝄞 and 😀, ﻿� at the end"
        val bytes = text.encodeToByteArray()
        decoded(bytes) shouldBe text
        decoded(bytes, 7, 12) shouldBe bytes.decodeToString(7, 12)
    }

    @Test
    fun `gives up on every malformed sequence`() {
        val malformed =
            listOf(
                intArrayOf(0x80),
                intArrayOf(0xC0, 0x80),
                intArrayOf(0xC1, 0xBF),
                intArrayOf(0xC2),
                intArrayOf(0xC2, 0x41),
                intArrayOf(0xE0, 0x80, 0x80),
                intArrayOf(0xE0, 0xA0),
                intArrayOf(0xED, 0xA0, 0x80),
                intArrayOf(0xEF, 0xBF, 0x41),
                intArrayOf(0xF0, 0x80, 0x80, 0x80),
                intArrayOf(0xF4, 0x90, 0x80, 0x80),
                intArrayOf(0xF1, 0x80, 0x80),
                intArrayOf(0xF5, 0x80, 0x80, 0x80),
                intArrayOf(0xFF),
            )
        for (sequence in malformed) {
            decoded(ByteArray(sequence.size) { sequence[it].toByte() }) shouldBe null
        }
    }

    @Test
    fun `agrees with the platform on any bytes it decodes and gives up only on malformed ones`() {
        val random = Random(20261215)
        val pieces = listOf("a", "é", "€", "𝄞", "߿", "퟿", "", "￿", "𐀀", "􏿿")
        repeat(5_000) {
            val text = buildString { repeat(random.nextInt(0, 12)) { append(pieces.random(random)) } }
            val bytes = text.encodeToByteArray()
            if (bytes.isNotEmpty() && random.nextInt(3) == 0) {
                bytes[random.nextInt(bytes.size)] = random.nextInt(256).toByte()
            }
            val ours = decoded(bytes)
            if (ours != null) ours shouldBe bytes.decodeToString()
            else bytes.decodeToString().encodeToByteArray().contentEquals(bytes) shouldBe false
        }
    }
}

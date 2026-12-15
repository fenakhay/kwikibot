package com.fenakhay.kwikibot.model

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class MwTimestampTest {

    private val moment = Instant.parse("2026-08-31T21:43:26Z")

    @Test
    fun `reads the ISO form the API returns`() {
        MwTimestamp.parse("2026-08-31T21:43:26Z") shouldBe moment
    }

    @Test
    fun `reads the compact form used by database fields and dumps`() {
        MwTimestamp.parse("20260831214326") shouldBe moment
    }

    @Test
    fun `writes the ISO form without fractional seconds`() {
        MwTimestamp.format(Instant.parse("2026-08-31T21:43:26.512Z")) shouldBe "2026-08-31T21:43:26Z"
        MwTimestamp.format(moment) shouldBe "2026-08-31T21:43:26Z"
    }

    @Test
    fun `writes the compact form`() {
        MwTimestamp.formatCompact(moment) shouldBe "20260831214326"
    }

    @Test
    fun `round-trips through both forms`() {
        MwTimestamp.parse(MwTimestamp.format(moment)) shouldBe moment
        MwTimestamp.parse(MwTimestamp.formatCompact(moment)) shouldBe moment
    }

    @Test
    fun `recognises every spelling of never`() {
        for (raw in listOf("infinity", "infinite", "indefinite", "never", "INFINITY", " infinity ")) {
            MwTimestamp.isNever(raw) shouldBe true
        }
        MwTimestamp.isNever("2026-08-31T21:43:26Z") shouldBe false
    }

    @Test
    fun `rejects what is not a timestamp`() {
        MwTimestamp.parseOrNull("").shouldBeNull()
        MwTimestamp.parseOrNull("infinity").shouldBeNull()
        MwTimestamp.parseOrNull("2026-13-45").shouldBeNull()
        MwTimestamp.parseOrNull("99999999999999").shouldBeNull()
        assertFailsWith<IllegalArgumentException> { MwTimestamp.parse("nonsense") }
    }

    @Test
    fun `reads the edges of each field as the general parser does`() {
        val edges =
            listOf(
                "0000-01-01T00:00:00Z",
                "0000-02-29T23:59:59Z",
                "1900-02-29T00:00:00Z",
                "1969-12-31T23:59:59Z",
                "1970-01-01T00:00:00Z",
                "2000-02-29T12:00:00Z",
                "2026-02-29T00:00:00Z",
                "2026-04-31T00:00:00Z",
                "2026-12-31T24:00:00Z",
                "2026-12-31T23:60:00Z",
                "2026-12-31T23:59:60Z",
                "9999-12-31T23:59:59Z",
                "00000101000000",
                "20000229120000",
                "20260229000000",
                "99991231235959",
                "2026-08-31t21:43:26Z",
                "2026-08-31T21:43:26z",
                "2026-08-31 21:43:26Z",
                "2026083121432 ",
                " 20260831214326",
                "2026-08-31T21:43:26Z ",
                "+026-08-31T21:43:26Z",
                "-0260831214326",
                "\u0662\u0660\u0662\u0666-08-31T21:43:26Z",
            )
        for (raw in edges) MwTimestamp.parseOrNull(raw) shouldBe reference(raw)
    }

    @Test
    fun `reads any string as the general parser does`() {
        val random = Random(20261215)
        val alphabet = "0123456789-:TZ +.\u0663"
        repeat(20_000) {
            val raw =
                when (it % 4) {
                    0 -> randomIso(random)
                    1 -> randomCompact(random)
                    2 -> mutated(randomIso(random), random, alphabet)
                    else -> mutated(randomCompact(random), random, alphabet)
                }
            MwTimestamp.parseOrNull(raw) shouldBe reference(raw)
        }
    }

    private fun two(value: Int) = value.toString().padStart(2, '0')

    private fun randomIso(random: Random): String =
        "${random.nextInt(0, 10_000).toString().padStart(4, '0')}-${two(random.nextInt(0, 14))}-" +
            "${two(random.nextInt(0, 33))}T${two(random.nextInt(0, 25))}:${two(random.nextInt(0, 61))}:" +
            "${two(random.nextInt(0, 61))}Z"

    private fun randomCompact(random: Random): String = randomIso(random).filter { it.isDigit() }

    private fun mutated(raw: String, random: Random, alphabet: String): String {
        val chars = raw.toCharArray()
        chars[random.nextInt(chars.size)] = alphabet[random.nextInt(alphabet.length)]
        return chars.concatToString()
    }

    /**
     * What [MwTimestamp.parseOrNull] gave before it read MediaWiki's own forms straight from their digits.
     */
    private fun reference(raw: String): Instant? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val compact = Regex("""(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})""").matchEntire(text)
        val iso =
            compact?.groupValues?.let { part ->
                "${part[1]}-${part[2]}-${part[3]}T${part[4]}:${part[5]}:${part[6]}Z"
            } ?: text
        return runCatching { Instant.parse(iso) }.getOrNull()
    }
}

package com.fenakhay.kwikibot.model

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlinx.datetime.IllegalTimeZoneException

class SignaturesTest {

    private val thread =
        """
        == A question ==

        Does anyone know? ~~~~ [[User:Someone|Someone]] ([[User talk:Someone|talk]])
        21:43, 31 August 2026 (UTC)

        :Yes. [[User:Other|Other]] ([[User talk:Other|talk]]) 09:12, 1 September 2026 (UTC)
        """
            .trimIndent()

    @Test
    fun `every signature in a thread is found in the order they appear`() {
        val found = Signatures.ENGLISH.findAll(thread)

        found.size shouldBe 2
        found.map { it.text } shouldBe
            listOf(
                "21:43, 31 August 2026 (UTC)",
                "09:12, 1 September 2026 (UTC)",
            )
    }

    @Test
    fun `the latest signature is when the discussion was last touched`() {
        val latest = Signatures.ENGLISH.latest(thread)

        latest?.instant shouldBe Instant.parse("2026-09-01T09:12:00Z")
    }

    @Test
    fun `the earliest is when it started`() {
        Signatures.ENGLISH.earliest(thread)?.instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `a signature carries where it sits so a thread can be cut in the right place`() {
        val first = Signatures.ENGLISH.findAll(thread).first()

        thread.substring(first.range) shouldBe first.text
    }

    @Test
    fun `the american order older signatures use is read too`() {
        val old = "Agreed. ~~~~ 14:05, August 3, 2019 (UTC)"

        Signatures.ENGLISH.latest(old)?.instant shouldBe Instant.parse("2019-08-03T14:05:00Z")
    }

    @Test
    fun `french signatures put the time last`() {
        val fr = "D'accord. [[Utilisateur:X|X]] 31 août 2026 à 21:43 (CEST)"

        Signatures.FRENCH.latest(fr)?.instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `german signatures abbreviate the month or do not`() {
        val abbreviated = "-- X 21:43, 31. Aug. 2026 (CEST)"
        val spelled = "-- X 21:43, 31. August 2026 (CEST)"

        Signatures.GERMAN.latest(abbreviated)?.instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
        Signatures.GERMAN.latest(spelled)?.instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `spanish signatures put the time first without a comma`() {
        val es = "Sí. X 21:43 31 ago 2026 (UTC)"

        Signatures.SPANISH.latest(es)?.instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `a page with no signature has no timestamps rather than a wrong one`() {
        Signatures.ENGLISH.latest("== A heading ==\n\nSome text with 21:43 in it.").shouldBeNull()
    }

    @Test
    fun `a month name this format does not know is skipped not guessed at`() {
        val wrong = "-- X 21:43, 31 Augustus 2026 (UTC)"

        Signatures.ENGLISH.latest(wrong).shouldBeNull()
    }

    @Test
    fun `an impossible date is skipped rather than rolled over into the next month`() {
        Signatures.ENGLISH.latest("-- X 21:43, 31 February 2026 (UTC)").shouldBeNull()
    }

    @Test
    fun `a timestamp written in non-ASCII digits is read`() {
        val devanagari = "-- X २१:४३, ३१ August २०२६ (UTC)"

        Signatures.ENGLISH.latest(devanagari)?.instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `a timestamp inside an HTML comment is not a reply`() {
        val page =
            """
            <!-- archived earlier:
            -- Old 09:00, 1 January 2020 (UTC)
            -->
            -- New 21:43, 31 August 2026 (UTC)
            """
                .trimIndent()

        val found = Signatures.ENGLISH.findAll(page)

        found.size shouldBe 1
        found.single().instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `masking a comment leaves the range pointing at the original text`() {
        val page = "<!-- x -->\n-- X 21:43, 31 August 2026 (UTC)"

        val found = Signatures.ENGLISH.findAll(page).single()

        page.substring(found.range) shouldBe found.text
        found.text shouldBe "21:43, 31 August 2026 (UTC)"
    }

    @Test
    fun `an unterminated comment swallows the rest of the page as MediaWiki renders it`() {
        val page = "-- X 21:43, 31 August 2026 (UTC)\n<!-- unfinished\n-- Y 22:00, 31 August 2026 (UTC)"

        val found = Signatures.ENGLISH.findAll(page)

        found.single().instant shouldBe Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `formats compose so a wiki that sees several languages can read them all`() {
        val mixed =
            """
            -- X 21:43, 31 August 2026 (UTC)
            -- Y 1 septembre 2026 à 09:12 (CEST)
            """
                .trimIndent()

        Signatures.ALL.findAll(mixed).size shouldBe 2
        Signatures.ALL.findAll(mixed).map { it.language } shouldBe listOf("en", "fr")
    }

    @Test
    fun `a language nothing is shipped for reads as english rather than failing`() {
        Signatures.forLanguage("xyz").findAll(thread).size shouldBe 2
    }

    @Test
    fun `each shipped language reads its own wiki's signatures`() {
        Signatures.forLanguage("fr") shouldBe Signatures.FRENCH
        Signatures.forLanguage("de") shouldBe Signatures.GERMAN
        Signatures.forLanguage("es") shouldBe Signatures.SPANISH
        Signatures.forLanguage("en") shouldBe Signatures.ENGLISH
    }

    @Test
    fun `a format missing a field or capturing something that is not a number matches nothing`() {
        val months = mapOf("august" to 8)
        val noMonth = SignatureFormat("xx", Regex("(?<hour>\\d{2}):(?<minute>\\d{2})"), months)
        val noYear =
            SignatureFormat(
                "xx",
                Regex("(?<hour>\\d{2}):(?<minute>\\d{2}), (?<day>\\d{1,2}) (?<month>\\p{L}+)"),
                months,
            )
        val wordForDay =
            SignatureFormat(
                "xx",
                Regex("(?<hour>\\d{2}):(?<minute>\\d{2}), (?<day>\\p{L}+) (?<month>\\p{L}+) (?<year>\\d{4})"),
                months,
            )

        noMonth.findAll("21:43, 31 August 2026").shouldBeEmpty()
        noYear.findAll("21:43, 31 August 2026").shouldBeEmpty()
        wordForDay.findAll("21:43, last August 2026").shouldBeEmpty()
    }

    @Test
    fun `a format whose month is optional reads nothing from a signature written without one`() {
        val monthOptional =
            SignatureFormat(
                "xx",
                Regex(
                    "(?<hour>\\d{2}):(?<minute>\\d{2}), (?<day>\\d{1,2})" +
                        "(?: (?<month>\\p{L}+))? (?<year>\\d{4})"
                ),
                mapOf("august" to 8),
            )

        monthOptional.findAll("21:43, 31 2026").shouldBeEmpty()
        monthOptional.findAll("21:43, 31 August 2026").single().instant shouldBe
            Instant.parse("2026-08-31T21:43:00Z")
    }

    @Test
    fun `a zone given by its name reads summer and winter time as the wiki wrote them`() {
        berlin("21:43, 31. Juli 2026 (CEST)") shouldBe Instant.parse("2026-07-31T19:43:00Z")
        berlin("21:43, 31. Oktober 2026 (CET)") shouldBe Instant.parse("2026-10-31T20:43:00Z")
    }

    @Test
    fun `a zone given by its name knows summer time decades back and years ahead`() {
        berlin("12:00, 1. Juli 2004 (CEST)") shouldBe Instant.parse("2004-07-01T10:00:00Z")
        berlin("12:00, 1. Juli 2033 (CEST)") shouldBe Instant.parse("2033-07-01T10:00:00Z")
    }

    @Test
    fun `a time the clocks skip is moved forward by the gap`() {
        berlin("02:30, 29. März 2026 (CEST)") shouldBe Instant.parse("2026-03-29T01:30:00Z")
    }

    @Test
    fun `a time the clocks pass twice is the earlier of the two`() {
        berlin("02:30, 25. Oktober 2026 (CEST)") shouldBe Instant.parse("2026-10-25T00:30:00Z")
    }

    @Test
    fun `a zone nothing is called is refused rather than read as UTC`() {
        assertFailsWith<IllegalTimeZoneException> {
            SignatureFormat(
                "de",
                Signatures.GERMAN.patterns().single(),
                BERLIN_MONTHS,
                zone = "Mars/Olympus_Mons",
            )
        }
    }

    private fun berlin(signature: String): Instant =
        SignatureFormat("de", Signatures.GERMAN.patterns().single(), BERLIN_MONTHS, zone = "Europe/Berlin")
            .findAll(signature)
            .single()
            .instant

    private companion object {
        val BERLIN_MONTHS = mapOf("märz" to 3, "juli" to 7, "oktober" to 10)
    }

    @Test
    fun `a signature dated in the future does not count as the latest`() {
        val thread = "-- A 21:43, 31 August 2026 (UTC)\n-- B 00:00, 1 January 2033 (UTC)"

        Signatures.ENGLISH.latest(thread, Instant.parse("2026-09-01T00:00:00Z"))?.instant shouldBe
            Instant.parse("2026-08-31T21:43:00Z")
        Signatures.ENGLISH.latest(thread, Instant.parse("2033-01-01T00:00:00Z"))?.instant shouldBe
            Instant.parse("2033-01-01T00:00:00Z")
    }
}

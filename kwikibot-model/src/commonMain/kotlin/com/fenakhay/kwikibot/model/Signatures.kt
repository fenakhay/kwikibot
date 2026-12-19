package com.fenakhay.kwikibot.model

import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Finds the timestamps that `~~~~` leaves behind.
 *
 * Exists for one job: an archiving bot needs to know when a discussion last had a reply, and the only record
 * of that is the signature timestamps in the page text. No API reports them.
 *
 * The formats differ by wiki, because MediaWiki renders a signature in the wiki's own language: `21:43, 31
 * August 2026 (UTC)` on en, `31 août 2026 à 21:43 (CEST)` on fr. What is here is the formats of several large
 * projects, plus [SignatureFormat] to add others.
 *
 * ```
 * val last = Signatures.ENGLISH.latest(page.text)
 * ```
 *
 * Housed here rather than in `kwikibot-wikitext`, where the plan put it: a signature timestamp is plain text
 * rather than markup, this is the same job [MwTimestamp] does for API timestamps, and the wikitext module
 * stays free of dependencies.
 */
public class Signatures(
    /**
     * The formats tried, in order.
     *
     * Public so a caller can rebuild them with a wiki's own month names and zone, which is what
     * `Wiki.signatures()` in `kwikibot-client` does.
     */
    public val formats: List<SignatureFormat>
) {

    /** Every signature timestamp in [wikitext], in the order they appear. */
    public fun findAll(wikitext: String): List<SignatureTime> =
        formats.flatMap { it.findAll(wikitext) }.sortedBy { it.range.first }

    /**
     * The most recent signature timestamp, or `null` if the text has none.
     *
     * A stamp more than a day past the clock's now is passed over: nobody signs from the future, and one that
     * counted would let a page keep an archiving bot away for as long as its stamp says.
     */
    public fun latest(wikitext: String): SignatureTime? = latest(wikitext, Clock.System.now())

    /** The most recent signature timestamp no more than a day past [now], or `null` if the text has none. */
    public fun latest(wikitext: String, now: Instant): SignatureTime? =
        findAll(wikitext).filter { it.instant <= now + FUTURE_SKEW }.maxByOrNull { it.instant }

    /** The earliest signature timestamp, which is when a discussion started. */
    public fun earliest(wikitext: String): SignatureTime? = findAll(wikitext).minByOrNull { it.instant }

    /** These formats and some more. */
    public operator fun plus(other: Signatures): Signatures = Signatures(formats + other.formats)

    /** The patterns these formats match, for rebuilding them against different month names. */
    public fun patterns(): List<Regex> = formats.map { it.pattern }

    /** The formats shipped for the wikis this library has been used against. */
    public companion object {

        /** `21:43, 31 August 2026 (UTC)`, and the American order older signatures use. */
        public val ENGLISH: Signatures =
            Signatures(
                listOf(
                    SignatureFormat(
                        "en",
                        Regex(
                            "(?<hour>\\p{Nd}{2}):(?<minute>\\p{Nd}{2}), (?<day>\\p{Nd}{1,2}) " +
                                "(?<month>\\p{L}+) (?<year>\\p{Nd}{4}) \\(UTC\\)"
                        ),
                        ENGLISH_MONTHS,
                    ),
                    SignatureFormat(
                        "en",
                        Regex(
                            "(?<hour>\\p{Nd}{2}):(?<minute>\\p{Nd}{2}), (?<month>\\p{L}+) " +
                                "(?<day>\\p{Nd}{1,2}), (?<year>\\p{Nd}{4}) \\(UTC\\)"
                        ),
                        ENGLISH_MONTHS,
                    ),
                )
            )

        /** `31 août 2026 à 21:43 (CEST)` */
        public val FRENCH: Signatures =
            Signatures(
                listOf(
                    SignatureFormat(
                        "fr",
                        Regex(
                            "(?<day>\\p{Nd}{1,2}) (?<month>\\p{L}+) (?<year>\\p{Nd}{4}) à " +
                                "(?<hour>\\p{Nd}{2}):(?<minute>\\p{Nd}{2}) \\(\\p{L}+\\)"
                        ),
                        FRENCH_MONTHS,
                    )
                )
            )

        /** `21:43, 31. Aug. 2026 (CEST)` */
        public val GERMAN: Signatures =
            Signatures(
                listOf(
                    SignatureFormat(
                        "de",
                        Regex(
                            "(?<hour>\\p{Nd}{2}):(?<minute>\\p{Nd}{2}), (?<day>\\p{Nd}{1,2})\\. " +
                                "(?<month>\\p{L}+)\\.? (?<year>\\p{Nd}{4}) \\(\\p{L}+\\)"
                        ),
                        GERMAN_MONTHS,
                    )
                )
            )

        /** `21:43 31 ago 2026 (UTC)` */
        public val SPANISH: Signatures =
            Signatures(
                listOf(
                    SignatureFormat(
                        "es",
                        Regex(
                            "(?<hour>\\p{Nd}{2}):(?<minute>\\p{Nd}{2}) (?<day>\\p{Nd}{1,2}) " +
                                "(?<month>\\p{L}+) (?<year>\\p{Nd}{4}) \\(UTC\\)"
                        ),
                        SPANISH_MONTHS,
                    )
                )
            )

        /** Every format this library ships. */
        public val ALL: Signatures = ENGLISH + FRENCH + GERMAN + SPANISH

        /**
         * The formats for a language code, or [ENGLISH] for a language not shipped.
         *
         * The shipped formats read their timestamps as UTC, which is right for en.wikipedia and wrong for any
         * wiki that signs in local time. Use `Wiki.signatures()` in `kwikibot-client` to get formats that
         * carry the wiki's own zone and its own month names.
         */
        public fun forLanguage(language: String): Signatures =
            when (language) {
                "fr" -> FRENCH
                "de" -> GERMAN
                "es" -> SPANISH
                else -> ENGLISH
            }
    }
}

/**
 * Month names to month numbers, in calendar order.
 *
 * Built from the order rather than written as pairs, so a month cannot be given the wrong number by a typo.
 * Alternative spellings for one month are separated by `|`: `Aug.` and `August` both appear on de.wikipedia
 * depending on when the signature was left.
 */
internal fun months(vararg spellings: String): Map<String, Int> = buildMap {
    spellings.forEachIndexed { index, month ->
        month.split('|').forEach { put(it, index + 1) }
    }
}

private val ENGLISH_MONTHS =
    months(
        "january",
        "february",
        "march",
        "april",
        "may",
        "june",
        "july",
        "august",
        "september",
        "october",
        "november",
        "december",
    )

private val FRENCH_MONTHS =
    months(
        "janvier",
        "février",
        "mars",
        "avril",
        "mai",
        "juin",
        "juillet",
        "août",
        "septembre",
        "octobre",
        "novembre",
        "décembre",
    )

private val GERMAN_MONTHS =
    months(
        "januar|jan",
        "februar|feb",
        "märz|mär",
        "april|apr",
        "mai",
        "juni|jun",
        "juli|jul",
        "august|aug",
        "september|sep",
        "oktober|okt",
        "november|nov",
        "dezember|dez",
    )

private val SPANISH_MONTHS =
    months(
        "enero|ene",
        "febrero|feb",
        "marzo|mar",
        "abril|abr",
        "mayo|may",
        "junio|jun",
        "julio|jul",
        "agosto|ago",
        "septiembre|sep",
        "octubre|oct",
        "noviembre|nov",
        "diciembre|dic",
    )

/** How far past now a signature may be dated and still count, for clocks that disagree. */
private val FUTURE_SKEW = 1.days

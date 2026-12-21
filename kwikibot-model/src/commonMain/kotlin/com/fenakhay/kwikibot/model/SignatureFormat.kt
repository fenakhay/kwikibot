package com.fenakhay.kwikibot.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant

/**
 * One wiki's signature format.
 *
 * @param language the code this format belongs to, carried onto every match it makes.
 * @param pattern must use the named groups `hour`, `minute`, `day`, `month` and `year`. Naming them rather
 *   than numbering them is what lets one class read formats whose fields come in different orders.
 * @param months the month names as that wiki writes them, lowercased, mapped to their number. Abbreviations
 *   are included where a wiki uses them, since `Aug.` and `August` both appear on de.wikipedia depending on
 *   when the signature was left.
 * @param instantOf what a time the pattern matches is as an instant, in the zone the format reads.
 */
public class SignatureFormat
private constructor(
    private val language: String,
    /** The pattern this format matches, exposed so a caller can reuse it with other months. */
    public val pattern: Regex,
    private val months: Map<String, Int>,
    private val instantOf: (LocalDateTime) -> Instant,
) {

    /**
     * A format whose timestamps are in [zone]. MediaWiki writes a local zone name into the signature —
     * `(CEST)` — and writes the time in that zone; reading it as UTC puts a discussion two hours in the past,
     * enough to archive a thread that is still active.
     *
     * A named zone such as `Europe/Berlin` needs `@js-joda/timezone` on JavaScript, where kotlinx-datetime
     * has no zones of its own; the constructor taking the zone's name does not.
     */
    public constructor(
        language: String,
        pattern: Regex,
        months: Map<String, Int>,
        zone: TimeZone = TimeZone.UTC,
    ) : this(
        language,
        pattern,
        months,
        { time: LocalDateTime -> time.toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE) },
    )

    /**
     * A format whose timestamps are in the zone named [zone], such as `Europe/Berlin`, which is how siteinfo
     * reports a wiki's.
     *
     * The zone comes from the platform: kotlinx-datetime's on the JVM and the native platforms, and the
     * runtime's `Intl` on JavaScript, so it works there with nothing more loaded.
     *
     * @throws kotlinx.datetime.IllegalTimeZoneException when no zone is called [zone].
     */
    public constructor(
        language: String,
        pattern: Regex,
        months: Map<String, Int>,
        zone: String,
    ) : this(language, pattern, months, wallClock(zone))

    /**
     * Every timestamp in [wikitext] this format matches.
     *
     * Text inside HTML comments is excluded. A commented-out discussion is not active, and a timestamp inside
     * one that counted as [Signatures.latest] would defer archiving forever.
     */
    public fun findAll(wikitext: String): List<SignatureTime> =
        pattern.findAll(withoutComments(wikitext)).mapNotNull { toTime(it, wikitext) }.toList()

    /**
     * The time [match] names, or `null` if it names none. Its text is read back from [original], since
     * masking the comments preserves offsets but not characters.
     */
    private fun toTime(match: MatchResult, original: String): SignatureTime? {
        val name = match.text("month")?.let { it.lowercase().trimEnd('.') }
        val month = months[name] ?: return null
        val moment = momentOf(match, month) ?: return null

        return SignatureTime(
            instant = instantOf(moment),
            text = original.substring(match.range),
            range = match.range,
            language = language,
        )
    }

    /**
     * The moment a match names, or `null` if it is not a real one.
     *
     * A lenient parser turns 31 February into 3 March, which is a date a bot would then act on.
     */
    private fun momentOf(match: MatchResult, month: Int): LocalDateTime? = runCatching {
        LocalDateTime(
            year = match.number("year"),
            month = month,
            day = match.number("day"),
            hour = match.number("hour"),
            minute = match.number("minute"),
        )
    }
        .getOrNull()

    private fun MatchResult.text(group: String): String? = runCatching { groups[group]?.value }.getOrNull()

    /**
     * A captured group as a number, in whatever numeral system the wiki writes.
     *
     * `toIntOrNull` reads ASCII only, so digits are folded to their numeric value first — a wiki writing
     * Devanagari or Arabic-Indic numerals is otherwise unparseable.
     */
    private fun MatchResult.number(group: String): Int {
        val digits = checkNotNull(text(group)) { "group '$group' did not match" }
        return digits.fold(0) { value, character ->
            val digit = character.digitToIntOrNull(DECIMAL)
            require(digit != null) { "group '$group' holds a non-digit: $digits" }
            value * DECIMAL + digit
        }
    }
}

/**
 * The text with HTML comment bodies replaced by spaces.
 *
 * Same length as the input, so a match range still indexes the original. Comments may span lines, and an
 * unterminated one runs to the end of the page, which is how MediaWiki renders it.
 */
private fun withoutComments(wikitext: String): String {
    if (COMMENT_OPEN !in wikitext) return wikitext

    val masked = StringBuilder(wikitext)
    var index = wikitext.indexOf(COMMENT_OPEN)

    while (index >= 0) {
        val closed = wikitext.indexOf(COMMENT_CLOSE, index + COMMENT_OPEN.length)
        val end = if (closed < 0) wikitext.length else closed + COMMENT_CLOSE.length

        for (position in index until end) {
            if (!masked[position].isWhitespace()) masked[position] = ' '
        }
        if (closed < 0) break

        index = wikitext.indexOf(COMMENT_OPEN, end)
    }

    return masked.toString()
}

private const val COMMENT_OPEN = "<!--"

private const val COMMENT_CLOSE = "-->"

/** The radix every wiki writes timestamps in, whatever glyphs it uses for the digits. */
private const val DECIMAL = 10

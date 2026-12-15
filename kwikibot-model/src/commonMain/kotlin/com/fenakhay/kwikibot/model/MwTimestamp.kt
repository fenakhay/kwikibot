@file:Suppress("MagicNumber")

package com.fenakhay.kwikibot.model

import kotlin.time.Instant

/**
 * The timestamp formats MediaWiki emits and accepts.
 *
 * The API returns ISO 8601 (`2026-08-31T21:43:26Z`), while database fields, `sort=timestamp` parameters and
 * older dumps use the compact form (`20260831214326`). Both are read; the ISO form is written, since every
 * modern endpoint accepts it.
 */
public object MwTimestamp {

    private val COMPACT =
        Regex("""(?<year>\d{4})(?<month>\d{2})(?<day>\d{2})(?<hour>\d{2})(?<minute>\d{2})(?<second>\d{2})""")

    /** Values MediaWiki uses to mean "no end", in protection expiries and block durations. */
    private val NEVER = setOf("infinity", "infinite", "indefinite", "never")

    /** Whether [raw] is one of MediaWiki's spellings of an expiry that never arrives. */
    public fun isNever(raw: String): Boolean = raw.trim().lowercase() in NEVER

    /**
     * Parses a MediaWiki timestamp in either the ISO 8601 or the compact form.
     *
     * @throws IllegalArgumentException if [raw] is neither.
     */
    public fun parse(raw: String): Instant =
        parseOrNull(raw) ?: throw IllegalArgumentException("not a MediaWiki timestamp: $raw")

    /** Parses a MediaWiki timestamp, returning `null` rather than throwing. */
    public fun parseOrNull(raw: String): Instant? = exactly(raw) ?: parsedOrNull(raw)

    /** What [parseOrNull] gives for anything [exactly] leaves: the form trimmed, matched and parsed. */
    private fun parsedOrNull(raw: String): Instant? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        val iso = text.compactToIso() ?: text
        return runCatching { Instant.parse(iso) }.getOrNull()
    }

    /**
     * Renders [instant] in the ISO 8601 form the API expects, to whole seconds. kotlinx-datetime prints
     * sub-second precision when it is non-zero, and MediaWiki does not accept fractional seconds in timestamp
     * parameters.
     */
    public fun format(instant: Instant): String {
        val text = instant.toString()
        val withoutFraction = text.substringBefore('.').removeSuffix("Z")
        return "${withoutFraction}Z"
    }

    /** Renders [instant] in the compact `YYYYMMDDHHMMSS` form. */
    public fun formatCompact(instant: Instant): String = format(instant).filter { it.isDigit() }

    /**
     * The moment [raw] names when it is written exactly as MediaWiki writes one, in either form, with ASCII
     * digits and every field in range, counted straight from its digits. Anything else is `null`, for the
     * regular expression and [Instant.parse] to decide, so that what is read never changes. Every revision of
     * a dump has a timestamp, so this runs millions of times over one.
     */
    @Suppress("ComplexCondition")
    private fun exactly(raw: String): Instant? {
        val iso = raw.length == ISO_LENGTH && isIsoPunctuation(raw)
        if (!iso && raw.length != COMPACT_LENGTH) return null
        val gap = if (iso) 1 else 0
        val year = digits(raw, 0, 4)
        val month = digits(raw, 4 + gap, 2)
        val day = digits(raw, 6 + 2 * gap, 2)
        val hour = digits(raw, 8 + 3 * gap, 2)
        val minute = digits(raw, 10 + 4 * gap, 2)
        val second = digits(raw, 12 + 5 * gap, 2)
        if (
            year < 0 ||
                month !in 1..12 ||
                day !in 1..daysIn(year, month) ||
                hour !in 0..23 ||
                minute !in 0..59 ||
                second !in 0..59
        ) {
            return null
        }
        val time = hour * SECONDS_PER_HOUR + minute * SECONDS_PER_MINUTE + second
        return Instant.fromEpochSeconds(epochDay(year, month, day) * SECONDS_PER_DAY + time)
    }

    private fun isIsoPunctuation(raw: String): Boolean =
        raw[4] == '-' && raw[7] == '-' && raw[10] == 'T' && raw[13] == ':' && raw[16] == ':' && raw[19] == 'Z'

    /** The number the [count] ASCII digits at [from] make, or -1 if any of them is not one. */
    private fun digits(raw: String, from: Int, count: Int): Int {
        var value = 0
        for (index in from until from + count) {
            val digit = raw[index] - '0'
            if (digit !in 0..9) return -1
            value = value * 10 + digit
        }
        return value
    }

    private fun isLeap(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    private fun daysIn(year: Int, month: Int): Int =
        when (month) {
            2 -> if (isLeap(year)) 29 else 28
            4,
            6,
            9,
            11 -> 30
            else -> 31
        }

    /** Days from 1970-01-01 to the date given, in the proleptic Gregorian calendar, for years 0 to 9999. */
    private fun epochDay(year: Int, month: Int, day: Int): Long {
        val shifted = if (month <= 2) year - 1 else year
        val era = (if (shifted >= 0) shifted else shifted - 399) / 400
        val yearOfEra = shifted - era * 400
        val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097L + dayOfEra - DAYS_TO_1970
    }

    private const val ISO_LENGTH = 20
    private const val COMPACT_LENGTH = 14
    private const val SECONDS_PER_MINUTE = 60
    private const val SECONDS_PER_HOUR = 3600
    private const val SECONDS_PER_DAY = 86_400L

    /** Days from 0000-03-01, where [epochDay] counts from, to 1970-01-01. */
    private const val DAYS_TO_1970 = 719_468L

    /** `20260831214326` to `2026-08-31T21:43:26Z`, or `null` if this is not the compact form. */
    private fun String.compactToIso(): String? {
        val groups = COMPACT.matchEntire(this)?.groups ?: return null
        fun part(name: String) = checkNotNull(groups[name]).value
        return "${part("year")}-${part("month")}-${part("day")}T" +
            "${part("hour")}:${part("minute")}:${part("second")}Z"
    }
}

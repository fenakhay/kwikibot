package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.model.SignatureFormat
import com.fenakhay.kwikibot.model.Signatures
import com.fenakhay.kwikibot.model.page.DatePages
import com.fenakhay.kwikibot.net.displayable
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.datetime.IllegalTimeZoneException

/**
 * Month names and signature formats taken from the wiki rather than from a table.
 *
 * An internationalisation library would answer a different question. CLDR says what French says; MediaWiki's
 * message files are translated separately and are what the wiki actually writes, and where they differ the
 * wiki is right by definition — it is the thing producing the text being parsed. So the names come from
 * `allmessages` and the zone from siteinfo, and the tables in `kwikibot-model` stay as the offline answer for
 * a dump reader or a test with no session.
 *
 * ```
 * val signatures = wiki.signatures()
 * val lastReply = signatures.latest(page.text)
 * ```
 */

/**
 * The month names this wiki writes, lowercased, mapped to their number.
 *
 * Both forms are included where a language has them. Polish writes `styczeń` on its own and `stycznia` in a
 * date, Russian `январь` and `января`; a parser that knows only one of the two fails on every signature or
 * half of every date page. So are the abbreviations, which signatures use on wikis such as de.wikipedia: `31.
 * Aug. 2026`. An abbreviation written with a dot is also kept without it.
 */
public suspend fun Wiki.monthNames(): Map<String, Int> {
    val keys = MONTH_KEYS + MONTH_GENITIVE_KEYS + MONTH_ABBREVIATION_KEYS
    val messages = meta.messages(keys)

    return buildMap {
        for (index in MONTH_KEYS.indices) {
            val number = index + 1
            for (key in
                listOf(MONTH_KEYS[index], MONTH_GENITIVE_KEYS[index], MONTH_ABBREVIATION_KEYS[index])) {
                val name = messages[key].orEmpty().lowercase().trim()
                if (name.isEmpty()) continue
                put(name, number)
                put(name.trimEnd('.'), number)
            }
        }
    }
}

/**
 * Signature formats for this wiki, in its own words and its own zone.
 *
 * The shape of a signature — which field comes first, whether a comma follows the time — is a MediaWiki date
 * format that the API does not publish, so the patterns still come from the small table in [Signatures]. What
 * the wiki supplies is everything that varies more: the month names and the zone the times are written in.
 *
 * That zone is why this exists. A signature on de.wikipedia reads `21:43, 31. Aug. 2026 (CEST)` and the time
 * in it is Berlin time; reading it as UTC dates the reply two hours early.
 */
public suspend fun Wiki.signatures(): Signatures {
    val months = monthNames()
    val language = info.language.code

    val patterns = Signatures.forLanguage(language).patterns()
    val zoned =
        try {
            patterns.map { pattern -> SignatureFormat(language, pattern, months, zone = info.timezone) }
        } catch (_: IllegalTimeZoneException) {
            log.warn {
                displayable(
                    "${info.server} names its zone '${info.timezone}', which is unknown here; reading its " +
                        "signatures as UTC, which can date a reply hours early"
                )
            }
            null
        }
    return Signatures(zoned ?: patterns.map { pattern -> SignatureFormat(language, pattern, months) })
}

/**
 * The day-page format for this wiki, or `null` if none is registered for its language.
 *
 * Only the month names come from the wiki. How a day page is *named* is a decision that community made —
 * de.wikipedia writes `15. Januar` where CLDR would say `15 Januar`, es `15 de enero` where CLDR says `15
 * enero`, and fr `1er janvier` for the first of the month — so the pattern stays in the registered format and
 * only the words are replaced.
 *
 * A wiki missing any month message gets the registered format unchanged, since a format with a hole in it
 * would build a title naming no month at all.
 */
public suspend fun Wiki.dayTitleFormat(): DatePages.DayFormat? {
    val registered = DatePages.format(info.language.code) ?: return null
    val names = meta.messages(MONTH_KEYS)

    val ordered = MONTH_KEYS.map { names[it] ?: return registered }
    return registered.copy(months = ordered)
}

/**
 * The message keys MediaWiki stores month names under, in calendar order. May's full name is `may_long`:
 * `may` is its abbreviation, which happens to be the same word in English.
 */
private val MONTH_KEYS =
    listOf(
        "january",
        "february",
        "march",
        "april",
        "may_long",
        "june",
        "july",
        "august",
        "september",
        "october",
        "november",
        "december",
    )

/** The keys of the month names as a date writes them, in the languages that inflect them. */
private val MONTH_GENITIVE_KEYS =
    listOf(
        "january-gen",
        "february-gen",
        "march-gen",
        "april-gen",
        "may-gen",
        "june-gen",
        "july-gen",
        "august-gen",
        "september-gen",
        "october-gen",
        "november-gen",
        "december-gen",
    )

/** The keys of the abbreviated month names. */
private val MONTH_ABBREVIATION_KEYS =
    listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

private val log = KotlinLogging.logger("com.fenakhay.kwikibot.client.WikiDates")

package com.fenakhay.kwikibot.bindings.dumps

import com.fenakhay.kwikibot.bindings.connect.userAgent
import com.fenakhay.kwikibot.client.model.dump.DumpCache
import com.fenakhay.kwikibot.client.model.dump.DumpSet
import com.fenakhay.kwikibot.client.model.dump.WikimediaDumps
import com.fenakhay.kwikibot.net.transport.HttpSettings
import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import io.ktor.client.engine.HttpClientEngine
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path

/**
 * The dump [name] names: `"current"`, the default, `"history"`, `"articles"` or `"multistream"`.
 *
 * @throws IllegalArgumentException when it names none of them.
 */
public fun dumpSetNamed(name: String?): DumpSet =
    if (name == null) DumpSet.Export.CURRENT
    else
        requireNotNull(DumpSet.of(name)) {
            "unknown dump set '$name'; use current, history, articles or multistream"
        }

/**
 * The day [text] names, written `2026-11-01` or `20261101`, or `null` when it is `null`.
 *
 * @throws IllegalArgumentException when it names no day.
 */
public fun dumpDateOf(text: String?): LocalDate? {
    if (text == null) return null
    val compact = COMPACT_DATE.matchEntire(text)?.destructured
    val day =
        if (compact == null) runCatching { LocalDate.parse(text) }.getOrNull()
        else {
            val [year, month, date] = compact
            runCatching { LocalDate(year.toInt(), month.toInt(), date.toInt()) }.getOrNull()
        }
    return requireNotNull(day) { "expected a date such as 2026-11-01, not '$text'" }
}

private val COMPACT_DATE = Regex("""(\d{4})(\d{2})(\d{2})""")

/**
 * The cache of dumps under [root], or unless given the one [DumpCache.default] picks.
 *
 * @throws IllegalStateException when no [root] is given and there is no directory to keep dumps in.
 */
public fun dumpCacheAt(root: String?): DumpCache = dumpCacheAt(root, DumpCache::default)

/** [dumpCacheAt], where [default] picks the cache when no [root] is given. */
internal fun dumpCacheAt(root: String?, default: () -> DumpCache?): DumpCache =
    if (root != null) {
        DumpCache(Path(root))
    } else {
        checkNotNull(default()) {
            "no directory to keep dumps in: give one, or set ${DumpCache.CACHE_VARIABLE}"
        }
    }

/**
 * Calls [block] with Wikimedia's dumps as the bot [contact] reaches reads them: downloading from [mirror]
 * when given, [connections] files at a time, two unless given, through [engine], or the platform's own when
 * it is `null`. The connections are closed when [block] returns.
 *
 * @throws IllegalArgumentException when [connections] is not from 1 to [WikimediaDumps.MAX_CONNECTIONS].
 */
public suspend fun <T> withWikimediaDumps(
    contact: String,
    mirror: String? = null,
    connections: Int? = null,
    engine: HttpClientEngine? = null,
    block: suspend (WikimediaDumps) -> T,
): T {
    val count = connections ?: WikimediaDumps.DEFAULT_CONNECTIONS
    return WikiHttpClient.create(HttpSettings(maxConcurrentRequests = count), engine = engine).use { client ->
        block(WikimediaDumps(client, userAgent(contact), mirror = mirror, connections = count))
    }
}

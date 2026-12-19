import com.fenakhay.kwikibot.bindings.dumps.dumpCacheAt
import com.fenakhay.kwikibot.bindings.dumps.dumpDateOf
import com.fenakhay.kwikibot.bindings.dumps.dumpNamespacesOf
import com.fenakhay.kwikibot.bindings.dumps.dumpSetNamed
import com.fenakhay.kwikibot.bindings.dumps.revisionsNamed
import com.fenakhay.kwikibot.bindings.dumps.withWikimediaDumps
import com.fenakhay.kwikibot.bindings.dumps.workersOf
import com.fenakhay.kwikibot.client.model.dump.CachedDump as ClientCachedDump
import com.fenakhay.kwikibot.client.model.dump.DumpCache
import com.fenakhay.kwikibot.client.model.dump.DumpProgress as ClientDumpProgress
import io.ktor.client.engine.HttpClientEngine
import kotlin.js.Promise
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise

/** A release of a dump on disk, which may still miss files. Its pages can be read once it is complete. */
@JsExport
public class CachedDump
internal constructor(private val dump: ClientCachedDump, private val cache: DumpCache) {

    /** The wiki's database name, such as `enwiktionary`. */
    public val wiki: String
        get() = dump.wiki

    /** Which dump it is. */
    public val set: DumpSet
        get() = dump.set.id.unsafeCast<DumpSet>()

    /** The day it was made, `2026-11-01`. */
    public val date: String
        get() = dump.date.toString()

    /** The directory its files are in. */
    public val directory: String
        get() = dump.directory.toString()

    /** Its page files, in the order their pages come. */
    public val files: Array<String>
        get() = dump.files.map { it.toString() }.toTypedArray()

    /** The index of a multistream dump, or `null` for any other. */
    public val index: String?
        get() = dump.index?.toString()

    /** The names of the files not yet on disk at their full size. */
    public val missing: Array<String>
        get() = dump.missing.toTypedArray()

    /** Whether every file is on disk, so that its pages can be read. */
    public val isComplete: Boolean
        get() = dump.isComplete

    /** Whether it is in a directory the cache only reads, such as Toolforge's `/public/dumps`. */
    public val isReadOnly: Boolean
        get() = dump.isReadOnly

    /** How many bytes its files on disk take. */
    public val size: Double
        get() = dump.size.toDouble()

    /**
     * The pages of the release, file after file in page order, as an async iterable, as [dumpPages] reads one
     * file. Throws for a release that misses files.
     *
     * @param namespaces the namespaces wanted, or every one when `null`.
     * @param workers how many threads to work on, of which decoding takes at most one per processor.
     * @param revisions `"latest"`, `"first"` or `"all"`: which revisions of each page to read.
     */
    @OptIn(DelicateCoroutinesApi::class)
    public fun pages(
        namespaces: Array<Int>? = null,
        workers: Int? = null,
        revisions: DumpRevisions? = null,
    ): AsyncIterable<DumpPage> =
        dump
            .flow(
                dumpNamespacesOf(namespaces?.asList()),
                workersOf(workers),
                revisionsNamed(revisions?.unsafeCast<String>()),
            )
            .toAsyncIterable(GlobalScope, ::DumpPage)

    /**
     * The pages whose title is in [titles], found through the index of a multistream dump, as
     * [dumpPagesByTitle] finds them. Throws for any other dump.
     */
    @OptIn(DelicateCoroutinesApi::class)
    public fun pagesByTitle(titles: Array<String>): AsyncIterable<DumpPage> =
        dump.lookup(titles = titles.toList()).toAsyncIterable(GlobalScope, ::DumpPage)

    /** The pages whose id is in [pageIds], as [pagesByTitle] finds them by title. */
    @OptIn(DelicateCoroutinesApi::class)
    public fun pagesById(pageIds: Array<Double>): AsyncIterable<DumpPage> =
        dump.lookup(pageIds = pageIds.map { it.toLong() }).toAsyncIterable(GlobalScope, ::DumpPage)

    /** What the release says about its wiki, from its first file. */
    public fun siteInfo(): DumpSiteInfo? = dump.siteInfo()?.let(::DumpSiteInfo)

    /**
     * Hashes every file there is and resolves to the names of those that do not hash to their sums. Those are
     * removed, for the next fetch to download again, unless the release is read-only.
     *
     * @param onProgress called as the files are read.
     */
    @OptIn(DelicateCoroutinesApi::class)
    public fun verify(onProgress: ((progress: DumpProgress) -> Unit)? = null): Promise<Array<String>> =
        GlobalScope.promise {
            cache.verify(dump) { onProgress?.invoke(DumpProgress(it)) }.toTypedArray()
        }

    /** Removes the release's files from the cache, leaving any other file in its directory. */
    @OptIn(DelicateCoroutinesApi::class)
    public fun remove(): Promise<Unit> = GlobalScope.promiseVoid { cache.remove(dump) }
}

/**
 * The dates Wikimedia has a release of [set] of [wiki] for, newest first, finished or not, as `2026-11-01`.
 *
 * @param wiki the wiki's database name, such as `enwiktionary`.
 * @param contact a URL or email address Wikimedia's operators can reach you at.
 * @param set which dump: `"current"` unless given.
 */
@JsExport
public fun dumpDates(wiki: String, contact: String, set: DumpSet? = null): Promise<Array<String>> =
    dumpDates(wiki, contact, set, engine = null)

/** [dumpDates] through [engine], or the platform's own when it is `null`. */
@OptIn(DelicateCoroutinesApi::class)
internal fun dumpDates(
    wiki: String,
    contact: String,
    set: DumpSet?,
    engine: HttpClientEngine?,
): Promise<Array<String>> = GlobalScope.promise {
    withWikimediaDumps(contact, engine = engine) { dumps ->
        dumps.dates(wiki, dumpSetNamed(set?.unsafeCast<String>())).map { it.toString() }.toTypedArray()
    }
}

/**
 * The newest finished release of [set] of [wiki] on Wikimedia's server, or `null` when it has none. Nothing
 * is downloaded but the list of its files.
 *
 * @param wiki the wiki's database name, such as `enwiktionary`.
 * @param contact a URL or email address Wikimedia's operators can reach you at.
 * @param set which dump: `"current"` unless given.
 */
@JsExport
public fun latestDump(wiki: String, contact: String, set: DumpSet? = null): Promise<DumpRelease?> =
    latestDump(wiki, contact, set, engine = null)

/** [latestDump] through [engine], or the platform's own when it is `null`. */
@OptIn(DelicateCoroutinesApi::class)
internal fun latestDump(
    wiki: String,
    contact: String,
    set: DumpSet?,
    engine: HttpClientEngine?,
): Promise<DumpRelease?> = GlobalScope.promise {
    withWikimediaDumps(contact, engine = engine) { dumps ->
        dumps.latest(wiki, dumpSetNamed(set?.unsafeCast<String>()))?.let(::DumpRelease)
    }
}

/**
 * Resolves to a finished release of a dump of [wiki] on disk, downloading what of it is missing. Files cut
 * short resume, and each is checked against Wikimedia's sum before it is kept. A release already in the
 * cache, or in Toolforge's `/public/dumps`, is read where it is and nothing is downloaded. Node only.
 *
 * @param wiki the wiki's database name, such as `enwiktionary`.
 * @param options which release, and how to download it.
 */
@JsExport
public fun fetchDump(wiki: String, options: FetchDumpOptions): Promise<CachedDump> =
    fetchDump(wiki, options, engine = null)

/** [fetchDump] through [engine], or the platform's own when it is `null`. */
@OptIn(DelicateCoroutinesApi::class)
internal fun fetchDump(
    wiki: String,
    options: FetchDumpOptions,
    engine: HttpClientEngine?,
): Promise<CachedDump> = GlobalScope.promise {
    val cache = dumpCacheAt(options.cache)
    val set = dumpSetNamed(options.set?.unsafeCast<String>())
    val date = dumpDateOf(options.date)
    val progress: (ClientDumpProgress) -> Unit = { options.onProgress?.invoke(DumpProgress(it)) }
    withWikimediaDumps(options.contact, options.mirror, options.connections, engine) { dumps ->
        val fetched =
            if (date == null) cache.fetchLatest(wiki, dumps, set, progress)
            else
                cache.find(wiki, set, date)
                    ?: cache.fetch(
                        checkNotNull(dumps.release(wiki, date, set)) {
                            "$wiki has no finished ${set.id} dump made on $date"
                        },
                        dumps,
                        progress,
                    )
        CachedDump(fetched, cache)
    }
}

/**
 * The releases in the cache of dumps, finished or not, and not those of directories it only reads. Node only.
 *
 * @param cache the directory dumps are kept in; `KWIKIBOT_DUMP_CACHE` or the user's cache directory unless
 *   given.
 */
@JsExport
public fun cachedDumps(cache: String? = null): Array<CachedDump> {
    val dumps = dumpCacheAt(cache)
    return dumps.list().map { CachedDump(it, dumps) }.toTypedArray()
}

/**
 * The newest finished release of [set] of [wiki] on disk, or the one made on [date]: in the cache, then in
 * Toolforge's `/public/dumps`. `null` when there is none. Nothing is downloaded. Node only.
 *
 * @param wiki the wiki's database name, such as `enwiktionary`.
 * @param set which dump: `"current"` unless given.
 * @param date the day of the release, `2026-11-01`.
 * @param cache the directory dumps are kept in; `KWIKIBOT_DUMP_CACHE` or the user's cache directory unless
 *   given.
 */
@JsExport
public fun findDump(
    wiki: String,
    set: DumpSet? = null,
    date: String? = null,
    cache: String? = null,
): CachedDump? {
    val dumps = dumpCacheAt(cache)
    return dumps.find(wiki, dumpSetNamed(set?.unsafeCast<String>()), dumpDateOf(date))?.let {
        CachedDump(it, dumps)
    }
}

/**
 * Removes all but the newest releases of each wiki and set from the cache, then the oldest of the rest while
 * they take more than `maxBytes`, and resolves to what was removed. A release being fetched is left alone.
 * Node only.
 *
 * @param options how many to keep, and where.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun pruneDumps(options: PruneDumpsOptions? = null): Promise<Array<CachedDump>> = GlobalScope.promise {
    val dumps = dumpCacheAt(options?.cache)
    dumps
        .prune(options?.keep ?: 1, options?.maxBytes?.toLong(), options?.dryRun ?: false)
        .map { CachedDump(it, dumps) }
        .toTypedArray()
}

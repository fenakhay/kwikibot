import com.fenakhay.kwikibot.bindings.client.eventsWithDefaults
import com.fenakhay.kwikibot.bindings.client.recentChangesWithDefaults
import com.fenakhay.kwikibot.bindings.client.watchlistChangesWithDefaults
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.service.TimeOrder as ClientTimeOrder
import kotlinx.coroutines.CoroutineScope

/**
 * What has happened on a wiki, reached as `wiki.logs`. Each listing pages as it is walked, and an option that
 * names none of its values throws `IllegalArgumentException` when the listing is asked for.
 */
@JsExport
public class LogService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    /** Entries from the wiki's logs, every log unless told. */
    public fun events(options: LogEventsOptions? = null): AsyncIterable<LogEvent> = listing {
        wiki.eventsWithDefaults(
            options?.type,
            options?.action,
            options?.user,
            options?.page,
            options?.namespaces?.asList(),
            timeOrder(options?.order),
            options?.start?.let(::instantOf),
            options?.end?.let(::instantOf),
            options?.limit,
        )
    }
        .toAsyncIterable(scope) { LogEvent(it, wiki.namespaces) }

    /** Recent changes, which mixes edits, page creations and log actions in one stream. */
    public fun recentChanges(options: RecentChangesOptions? = null): AsyncIterable<RecentChange> = listing {
        wiki.recentChangesWithDefaults(
            options?.namespaces?.asList(),
            options?.types?.map { it.unsafeCast<String>() },
            options?.user,
            options?.show?.map { it.unsafeCast<String>() },
            options?.tag,
            options?.topOnly,
            timeOrder(options?.order),
            options?.start?.let(::instantOf),
            options?.end?.let(::instantOf),
            options?.limit,
        )
    }
        .toAsyncIterable(scope) { RecentChange(it, wiki.namespaces) }

    /** Changes to the pages on the watchlist of the account logged in. */
    public fun watchlistChanges(options: WatchlistChangesOptions? = null): AsyncIterable<RecentChange> =
        listing {
            wiki.watchlistChangesWithDefaults(
                options?.namespaces?.asList(),
                options?.types?.map { it.unsafeCast<String>() },
                options?.show?.map { it.unsafeCast<String>() },
                options?.allRevisions,
                timeOrder(options?.order),
                options?.start?.let(::instantOf),
                options?.end?.let(::instantOf),
                options?.limit,
            )
        }
        .toAsyncIterable(scope) { RecentChange(it, wiki.namespaces) }

    private fun timeOrder(order: TimeOrder?): ClientTimeOrder? = enumOf("order", order)
}

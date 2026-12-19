import com.fenakhay.kwikibot.bindings.client.abuseFiltersWithDefaults
import com.fenakhay.kwikibot.bindings.client.abuseLogWithDefaults
import com.fenakhay.kwikibot.bindings.client.extractsWithDefaults
import com.fenakhay.kwikibot.bindings.client.globalUserWithDefaults
import com.fenakhay.kwikibot.bindings.client.nearbyWithDefaults
import com.fenakhay.kwikibot.bindings.client.newPageStatsWithDefaults
import com.fenakhay.kwikibot.bindings.client.newPagesWithDefaults
import com.fenakhay.kwikibot.bindings.client.notificationsWithDefaults
import com.fenakhay.kwikibot.bindings.client.reviewWithDefaults
import com.fenakhay.kwikibot.bindings.client.reviewedNamed
import com.fenakhay.kwikibot.bindings.client.thankWithDefaults
import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.service.AbuseFilterOrder as ClientAbuseFilterOrder
import com.fenakhay.kwikibot.client.service.AbuseFilterProperty as ClientAbuseFilterProperty
import com.fenakhay.kwikibot.client.service.AbuseLogProperty as ClientAbuseLogProperty
import com.fenakhay.kwikibot.client.service.ExtensionService as ClientExtensionService
import com.fenakhay.kwikibot.client.service.GlobalUserProperty as ClientGlobalUserProperty
import com.fenakhay.kwikibot.client.service.NewPagesOrder as ClientNewPagesOrder
import com.fenakhay.kwikibot.client.service.TimeOrder as ClientTimeOrder
import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/**
 * What a wiki can do only because an extension is installed, reached as `wiki.extensions`. Every method
 * rejects when its extension is not installed, or for a listing throws on walking it, since an empty result
 * would read as "nothing there".
 */
@JsExport
public class ExtensionService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    /** The name of GeoData, as `has` takes it. */
    public val geoData: String
        get() = ClientExtensionService.GEO_DATA

    /** The name of PageImages, as `has` takes it. */
    public val pageImagesExtension: String
        get() = ClientExtensionService.PAGE_IMAGES

    /** The name of TextExtracts, as `has` takes it. */
    public val textExtracts: String
        get() = ClientExtensionService.TEXT_EXTRACTS

    /** The name of WikibaseClient, as `has` takes it. */
    public val wikibaseClient: String
        get() = ClientExtensionService.WIKIBASE_CLIENT

    /** The name of Linter, as `has` takes it. */
    public val linter: String
        get() = ClientExtensionService.LINTER

    /** The name of Echo, as `has` takes it. */
    public val echo: String
        get() = ClientExtensionService.ECHO

    /** The name of Thanks, as `has` takes it. */
    public val thanks: String
        get() = ClientExtensionService.THANKS

    /** The name of UrlShortener, as `has` takes it. */
    public val urlShortener: String
        get() = ClientExtensionService.URL_SHORTENER

    /** The name of FlaggedRevs, as `has` takes it. */
    public val flaggedRevs: String
        get() = ClientExtensionService.FLAGGED_REVS

    /** The name of AbuseFilter, as `has` takes it, which has a space. */
    public val abuseFilter: String
        get() = ClientExtensionService.ABUSE_FILTER

    /** The name of PageTriage, as `has` takes it. */
    public val pageTriage: String
        get() = ClientExtensionService.PAGE_TRIAGE

    /** The name of CentralAuth, as `has` takes it. */
    public val centralAuth: String
        get() = ClientExtensionService.CENTRAL_AUTH

    /** The most accounts `newPages` and `newPageStats` can filter by at once. */
    public val maxCreators: Int
        get() = ClientExtensionService.MAX_CREATORS

    /** Whether [extension] is installed, by the name MediaWiki reports. */
    public fun has(extension: String): Boolean = wiki.extensions.has(extension)

    /** The coordinates of each of [titles] that has any, from GeoData. */
    public fun coordinates(titles: Array<String>): Promise<Array<PageCoordinates>> = scope.promise {
        wiki.extensions
            .coordinates(refs(titles))
            .map { [ref, found] -> PageCoordinates(wiki.titleOf(ref), found) }
            .toTypedArray()
    }

    /**
     * The titles of the pages near a point, nearest first, from GeoData.
     *
     * @param latitude degrees north of the equator.
     * @param longitude degrees east of the meridian.
     * @param radius in metres, 1000 unless given. The wiki caps it.
     * @param limit how many to return, 10 unless given.
     */
    public fun nearby(
        latitude: Double,
        longitude: Double,
        radius: Int? = null,
        limit: Int? = null,
    ): Promise<Array<String>> = scope.promise {
        wiki.nearbyWithDefaults(latitude, longitude, radius, limit).map(wiki::titleOf).toTypedArray()
    }

    /**
     * The lead image of each of [titles] that has one, from PageImages, as a file name without its namespace.
     */
    public fun pageImages(titles: Array<String>): Promise<Array<PageValue>> = scope.promise {
        values(wiki.extensions.pageImages(refs(titles)))
    }

    /**
     * The opening plain text of each of [titles], from TextExtracts: [sentences] sentences, 2 unless given,
     * or the whole lead section with `0`.
     */
    public fun extracts(titles: Array<String>, sentences: Int? = null): Promise<Array<PageValue>> =
        scope.promise {
            values(wiki.extractsWithDefaults(titles.asList(), sentences))
        }

    /** The Wikidata item each of [titles] is about, where it has one, from WikibaseClient. */
    public fun wikibaseItems(titles: Array<String>): Promise<Array<PageValue>> = scope.promise {
        values(wiki.extensions.wikibaseItems(refs(titles)))
    }

    /** The problems Linter found, of [category] when given, the first [limit] when given. */
    public fun lintErrors(category: String? = null, limit: Int? = null): AsyncIterable<LintError> = listing {
        wiki.extensions.lintErrors(category, limit)
    }
        .toAsyncIterable(scope) { LintError(it, wiki) }

    /** This session's notifications, from Echo, at most [limit], 25 unless given. */
    public fun notifications(unreadOnly: Boolean = false, limit: Int? = null): Promise<Array<Notification>> =
        scope.promise {
            wiki.notificationsWithDefaults(unreadOnly, limit).map(::Notification).toTypedArray()
        }

    /** Thanks the author of [revision], through Thanks. It cannot be taken back. */
    public fun thank(revision: Double, source: String? = null): Promise<Unit> = scope.promiseVoid {
        wiki.thankWithDefaults(revisionIdOf(revision), source)
    }

    /** A short URL for [url], from UrlShortener. */
    public fun shortenUrl(url: String): Promise<String> = scope.promise { wiki.extensions.shortenUrl(url) }

    /** The reviewed state of each of [titles] that has ever been reviewed, from FlaggedRevs. */
    public fun flagged(titles: Array<String>): Promise<Array<FlaggedInfo>> = scope.promise {
        wiki.extensions
            .flagged(refs(titles))
            .map { [ref, info] -> FlaggedInfo(wiki.titleOf(ref), info) }
            .toTypedArray()
    }

    /**
     * Marks [revision] reviewed. Needs the `review` right.
     *
     * @param revision the revision.
     * @param flags the review dimensions the wiki defines, by name. The wiki's defaults unless given.
     * @param comment the note to record with the review.
     */
    public fun review(
        revision: Double,
        flags: Record<String, Int>? = null,
        comment: String = "",
    ): Promise<Unit> = scope.promiseVoid {
        wiki.reviewWithDefaults(revisionIdOf(revision), flags?.toMap(), comment)
    }

    /** The abuse filters the wiki defines, from AbuseFilter. Needs the `abusefilter-view` right. */
    public fun abuseFilters(options: AbuseFiltersOptions? = null): AsyncIterable<AbuseFilter> = listing {
        wiki.abuseFiltersWithDefaults(
            options?.show?.map { it.unsafeCast<String>() },
            options?.properties?.map {
                enumArgument<ClientAbuseFilterProperty>("properties", it.unsafeCast<String>())
            },
            enumOf<ClientAbuseFilterOrder>("order", options?.order),
            options?.limit,
        )
    }
        .toAsyncIterable(scope, ::AbuseFilter)

    /**
     * What the abuse filters caught, newest first unless told, from AbuseFilter's log. Needs the
     * `abusefilter-log` right. What this account may not see of an entry is `null`, and an entry hidden from
     * it is left out.
     */
    public fun abuseLog(options: AbuseLogOptions? = null): AsyncIterable<AbuseLogEntry> = listing {
        wiki.abuseLogWithDefaults(
            options?.filters?.asList(),
            options?.user,
            options?.page,
            enumOf<ClientTimeOrder>("order", options?.order),
            options?.start?.let(::instantOf),
            options?.end?.let(::instantOf),
            options?.properties?.map {
                enumArgument<ClientAbuseLogProperty>("properties", it.unsafeCast<String>())
            },
            options?.limit,
        )
    }
        .toAsyncIterable(scope) { AbuseLogEntry(it, wiki) }

    /** The pages in the new pages feed, from PageTriage: the list a patrolling bot works through. */
    public fun newPages(options: NewPagesOptions? = null): AsyncIterable<TriagePage> = listing {
        wiki.newPagesWithDefaults(
            options?.namespace,
            reviewedNamed(options?.reviewed?.unsafeCast<String>()),
            options?.redirects,
            options?.creators?.asList(),
            options?.hideOwnPages,
            enumOf<ClientNewPagesOrder>("order", options?.order),
            options?.limit,
        )
    }
        .toAsyncIterable(scope) { TriagePage(it, wiki) }

    /** How long the new pages backlog is, from PageTriage. */
    public fun newPageStats(options: NewPageStatsOptions? = null): Promise<TriageStats> = scope.promise {
        TriageStats(
            wiki.newPageStatsWithDefaults(
                options?.namespace,
                options?.creators?.asList(),
                options?.hideOwnPages,
            )
        )
    }

    /**
     * The global account [name] names, or this session's own unless given, from CentralAuth, or `null` when
     * there is no such account. Rejects when CentralAuth is not installed, and for a name no account can
     * have, which is what a session that is not logged in asking for its own is.
     */
    public fun globalUser(
        name: String? = null,
        options: GlobalUserOptions? = null,
    ): Promise<GlobalUserInfo?> = scope.promise {
        wiki
            .globalUserWithDefaults(
                name,
                options?.properties?.map {
                    enumArgument<ClientGlobalUserProperty>("properties", it.unsafeCast<String>())
                },
            )
            ?.let(::GlobalUserInfo)
    }

    private fun refs(titles: Array<String>): List<PageRef> = titles.map { wiki.ref(it) }

    private fun values(found: Map<PageRef, String>): Array<PageValue> =
        found.map { [ref, value] -> PageValue(wiki.titleOf(ref), value) }.toTypedArray()
}

package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.internal.wire.Registry
import com.fenakhay.kwikibot.client.service.LogService
import com.fenakhay.kwikibot.client.service.TimeOrder
import com.fenakhay.kwikibot.model.MwTimestamp
import com.fenakhay.kwikibot.model.log.LogEvent
import com.fenakhay.kwikibot.model.log.RecentChange
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.ActivityDecoder
import com.fenakhay.kwikibot.protocol.decode.Continuation
import com.fenakhay.kwikibot.protocol.decode.OptionSet
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class ApiLogService(
    transport: MediaWikiTransport,
    private val activity: ActivityDecoder,
    private val namespaces: NamespaceMap,
    identity: Identity,
) : LogService {

    private val continuation = Continuation(transport)

    /**
     * Whether this session may ask if a change was patrolled.
     *
     * MediaWiki refuses the flag, and with it the whole query, to an account holding neither right, which is
     * every anonymous client, and a bot unless one of its groups grants one: MediaWiki's own `bot` group does
     * not. The rights were read at login, so deciding costs no request. A wiki with patrolling switched off
     * refuses the flag even to an account that holds one.
     */
    private val seesPatrol = PATROL_RIGHTS.any { it in identity }

    private val recentChangeProps =
        if (seesPatrol) Registry.RECENT_CHANGES else Registry.RECENT_CHANGES_WITHOUT_PATROL

    private val watchlistProps = if (seesPatrol) Registry.WATCHLIST else Registry.WATCHLIST_WITHOUT_PATROL

    /** Sends the type only without an action: the API takes one or the other, and an action names its log. */
    override fun events(
        type: String?,
        action: String?,
        user: String?,
        page: PageRef?,
        namespaces: Set<Namespace>,
        order: TimeOrder,
        start: Instant?,
        end: Instant?,
        limit: Int?,
    ): Flow<LogEvent> =
        continuation
            .list(
                ApiRequest.of(
                    "query",
                    "list" to "logevents",
                    "leaction" to action,
                    "letype" to type?.takeIf { action == null },
                    "leuser" to user,
                    "letitle" to page?.let { this.namespaces.format(it.title) },
                    "lenamespace" to
                        namespaces.takeIf { it.isNotEmpty() }?.joinToString("|") { it.id.toString() },
                    "ledir" to order.apiValue,
                    "lestart" to start?.let { MwTimestamp.format(it) },
                    "leend" to end?.let { MwTimestamp.format(it) },
                    "leprop" to Registry.LOG_EVENTS.joined,
                    "lelimit" to limitParam(limit),
                ),
                "logevents",
            )
            .map { activity.decodeLogEvent(it) }
            .limitedTo(limit)

    override fun recentChanges(
        namespaces: Set<Namespace>,
        types: Set<String>,
        user: String?,
        show: OptionSet,
        tag: String?,
        topOnly: Boolean,
        order: TimeOrder,
        start: Instant?,
        end: Instant?,
        limit: Int?,
    ): Flow<RecentChange> =
        continuation
            .list(
                ApiRequest.of(
                    "query",
                    "list" to "recentchanges",
                    "rcnamespace" to
                        namespaces.takeIf { it.isNotEmpty() }?.joinToString("|") { it.id.toString() },
                    "rctype" to types.takeIf { it.isNotEmpty() }?.joinToString("|"),
                    "rcuser" to user,
                    "rcshow" to show.toParam(),
                    "rctag" to tag,
                    "rctoponly" to if (topOnly) "1" else null,
                    "rcdir" to order.apiValue,
                    "rcstart" to start?.let { MwTimestamp.format(it) },
                    "rcend" to end?.let { MwTimestamp.format(it) },
                    "rcprop" to recentChangeProps.joined,
                    "rclimit" to limitParam(limit),
                ),
                "recentchanges",
            )
            .map { activity.decodeRecentChange(it) }
            .limitedTo(limit)

    override fun watchlistChanges(
        namespaces: Set<Namespace>,
        types: Set<String>,
        show: OptionSet,
        allRevisions: Boolean,
        order: TimeOrder,
        start: Instant?,
        end: Instant?,
        limit: Int?,
    ): Flow<RecentChange> =
        continuation
            .list(
                ApiRequest.of(
                    "query",
                    "list" to "watchlist",
                    "wlnamespace" to
                        namespaces.takeIf { it.isNotEmpty() }?.joinToString("|") { it.id.toString() },
                    "wltype" to types.takeIf { it.isNotEmpty() }?.joinToString("|"),
                    "wlshow" to show.toParam(),
                    "wlallrev" to if (allRevisions) "1" else null,
                    "wldir" to order.apiValue,
                    "wlstart" to start?.let { MwTimestamp.format(it) },
                    "wlend" to end?.let { MwTimestamp.format(it) },
                    "wlprop" to watchlistProps.joined,
                    "wllimit" to limitParam(limit),
                ),
                "watchlist",
            )
            .map { activity.decodeRecentChange(it) }
            .limitedTo(limit)

    private companion object {
        /** Either one lets a session see the patrol flag. */
        private val PATROL_RIGHTS = setOf("patrol", "patrolmarks")
    }
}

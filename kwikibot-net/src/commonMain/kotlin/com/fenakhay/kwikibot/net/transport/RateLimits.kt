package com.fenakhay.kwikibot.net.transport

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The limits a wiki sets on how often the account does each thing, such as `edit` 90 times a minute, which
 * `meta=userinfo&uiprop=ratelimits` lists, and the action each request counts against.
 */
internal object RateLimits {

    /** What asks the wiki for the account's limits. */
    val REQUEST: ApiRequest =
        ApiRequest.of("query", "meta" to "userinfo", "uiprop" to "ratelimits").copy(cacheable = false)

    /**
     * The least time between two requests of each limited action that keeps under its limit, from [answer].
     * An action can be limited for the account, its address and its group at once, and the strictest counts.
     * A tenth is added, so that the edge of the wiki's window never counts one request too many. A limit of
     * no requests at all is left out, since no pace keeps under it.
     */
    fun spacingsOf(answer: JsonObject): Map<String, Duration> {
        val listed =
            answer.objectAt("query")?.objectAt("userinfo")?.objectAt("ratelimits") ?: return emptyMap()
        return listed.mapNotNull { [action, kinds] -> strictest(kinds)?.let { action to it } }.toMap()
    }

    /**
     * The longest spacing any of [kinds] asks for, which are the limits on one action by whom each applies
     * to, or `null` when none of them sets a pace.
     */
    private fun strictest(kinds: JsonElement): Duration? =
        (kinds as? JsonObject)?.let { limits -> limits.values.mapNotNull(::spacingOf).maxOrNull() }

    /**
     * The action [request] counts against: its module, as MediaWiki names the limit, and `edit` for a write
     * to Wikibase, whose edits count as edits.
     */
    fun actionOf(request: ApiRequest): String =
        if (request.isWrite && request.action.startsWith(WIKIBASE)) EDIT
        else LIMITS_OF[request.action] ?: request.action

    /** Whether [request] asks for the account's limits, whoever sent it, so its answer can be kept to. */
    fun asksFor(request: ApiRequest): Boolean =
        request.action == "query" &&
            "userinfo" in request.params["meta"].orEmpty().split('|') &&
            "ratelimits" in request.params["uiprop"].orEmpty().split('|')

    /** [spacings] as a log line says them, `edit every 733ms, move every 8.25s`, or `nothing` when empty. */
    fun describe(spacings: Map<String, Duration>): String =
        spacings.entries
            .sortedBy { it.key }
            .joinToString { [action, spacing] -> "$action every $spacing" }
            .ifEmpty { "nothing" }

    private fun spacingOf(limit: JsonElement): Duration? {
        val fields = limit as? JsonObject ?: return null
        val hits = fields["hits"]?.let { it.jsonPrimitive.intOrNull } ?: 0
        val window = fields["seconds"]?.let { it.jsonPrimitive.doubleOrNull } ?: 0.0
        return if (hits > 0 && window > 0) window.seconds / hits * MARGIN else null
    }

    private fun JsonObject.objectAt(key: String): JsonObject? = this[key] as? JsonObject

    private const val EDIT = "edit"
    private const val WIKIBASE = "wb"
    private const val MARGIN = 1.1

    /** The modules whose limit MediaWiki names otherwise. */
    private val LIMITS_OF =
        mapOf(
            "changecontentmodel" to "editcontentmodel",
            "changetags" to "changetag",
            "thank" to "thanks-notification",
        )
}

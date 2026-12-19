package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.service.PurgeStatus
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.flag
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.throwOnError
import kotlinx.serialization.json.JsonObject

/**
 * Purges [refs] through [transport], [batchSize] titles a request, and says what the wiki did to each page it
 * answered for. A purge needs no token and no edit, so it is sent as a read.
 */
internal suspend fun purged(
    transport: MediaWikiTransport,
    namespaces: NamespaceMap,
    batchSize: Int,
    refs: Collection<PageRef>,
    forceLinkUpdate: Boolean,
): Map<PageRef, PurgeStatus> {
    if (refs.isEmpty()) return emptyMap()
    val byTitle = refs.groupBy { namespaces.format(it.title.withoutFragment()) }
    val results = LinkedHashMap<PageRef, PurgeStatus>()
    for (batch in byTitle.keys.chunked(batchSize)) {
        val parameters = buildMap {
            put("action", "purge")
            put("titles", batch.joinToString("|"))
            if (forceLinkUpdate) put("forcelinkupdate", "1")
        }
        val statuses = purgeStatuses(transport.call(ApiRequest(parameters, RequestKind.READ)).throwOnError())
        for (title in batch) {
            val status = statuses[title] ?: continue
            byTitle.getValue(title).forEach { results[it] = status }
        }
    }
    return results
}

/**
 * What a purge [answer] says of each page, by its title as the wiki writes it and, for a title the wiki
 * normalized, as it was asked.
 */
internal fun purgeStatuses(answer: JsonObject): Map<String, PurgeStatus> {
    val asked =
        answer
            .array("normalized")
            .objects()
            .mapNotNull { normalized ->
                normalized.string("to")?.let { to -> normalized.string("from")?.let { to to it } }
            }
            .toMap()
    val statuses = LinkedHashMap<String, PurgeStatus>()
    for (page in answer.array("purge").objects()) {
        val title = page.string("title") ?: continue
        val status =
            when {
                page.flag("invalid") -> PurgeStatus.INVALID
                page.flag("missing") -> PurgeStatus.MISSING
                page.flag("purged") -> PurgeStatus.PURGED
                else -> PurgeStatus.NOT_PURGED
            }
        statuses[title] = status
        asked[title]?.let { statuses[it] = status }
    }
    return statuses
}

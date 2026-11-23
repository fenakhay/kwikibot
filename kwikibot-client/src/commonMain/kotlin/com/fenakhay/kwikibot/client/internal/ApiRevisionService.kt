package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.internal.wire.Registry
import com.fenakhay.kwikibot.client.raiseBadToken
import com.fenakhay.kwikibot.client.service.HistoryOrder
import com.fenakhay.kwikibot.client.service.RevisionPart
import com.fenakhay.kwikibot.client.service.RevisionService
import com.fenakhay.kwikibot.model.MwTimestamp
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.Revision
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.Continuation
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.throwOnError
import com.fenakhay.kwikibot.wikitext.MagicWords
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.JsonObject

internal class ApiRevisionService(
    private val transport: MediaWikiTransport,
    private val tokens: TokenStore,
    private val decoder: PageDecoder,
    private val namespaces: NamespaceMap,
    private val batchSize: Int = DEFAULT_BATCH,
    /** The spellings of the wiki's redirect magic word, read when first needed. */
    private val redirects: suspend () -> MagicWords = { ParserSettings.DEFAULT_REDIRECTS },
) : RevisionService {

    private val continuation = Continuation(transport)

    override fun history(
        page: PageRef,
        order: HistoryOrder,
        start: Instant?,
        end: Instant?,
        user: String?,
        excludeUser: String?,
        limit: Int?,
    ): Flow<Revision> {
        val request =
            ApiRequest.of(
                "query",
                "prop" to "revisions",
                "titles" to namespaces.format(page.title),
                "rvprop" to Registry.REVISIONS.joined,
                "rvdir" to order.apiValue,
                "rvstart" to start?.let { MwTimestamp.format(it) },
                "rvend" to end?.let { MwTimestamp.format(it) },
                "rvuser" to user,
                "rvexcludeuser" to excludeUser,
                "rvlimit" to limitParam(limit),
            )
        return revisionsIn(continuation.pages(request), limit)
    }

    override fun allRevisions(
        namespaces: Set<Namespace>,
        user: String?,
        order: HistoryOrder,
        start: Instant?,
        end: Instant?,
        limit: Int?,
    ): Flow<Revision> =
        revisionsUnder(
            "allrevisions",
            limit,
            "arvnamespace" to namespaces.takeIf { it.isNotEmpty() }?.joinToString("|") { it.id.toString() },
            "arvuser" to user,
            "arvdir" to order.apiValue,
            "arvstart" to start?.let { MwTimestamp.format(it) },
            "arvend" to end?.let { MwTimestamp.format(it) },
            "arvprop" to Registry.ALL_REVISIONS.joined,
            "arvlimit" to limitParam(limit),
        )

    override fun allDeletedRevisions(
        namespaces: Set<Namespace>,
        user: String?,
        order: HistoryOrder,
        start: Instant?,
        end: Instant?,
        limit: Int?,
    ): Flow<Revision> =
        revisionsUnder(
            "alldeletedrevisions",
            limit,
            "adrnamespace" to namespaces.takeIf { it.isNotEmpty() }?.joinToString("|") { it.id.toString() },
            "adruser" to user,
            "adrdir" to order.apiValue,
            "adrstart" to start?.let { MwTimestamp.format(it) },
            "adrend" to end?.let { MwTimestamp.format(it) },
            "adrprop" to Registry.ALL_DELETED_REVISIONS.joined,
            "adrlimit" to limitParam(limit),
        )

    /** Read under the module's own name, `deletedrevisions`, where the list modules say `revisions`. */
    override fun deletedHistory(
        page: PageRef,
        order: HistoryOrder,
        limit: Int?,
    ): Flow<Revision> {
        val request =
            ApiRequest.of(
                "query",
                "prop" to "deletedrevisions",
                "titles" to namespaces.format(page.title),
                "drvprop" to Registry.DELETED_REVISIONS.joined,
                "drvdir" to order.apiValue,
                "drvlimit" to limitParam(limit),
            )
        return revisionsIn(continuation.pages(request), limit, "deletedrevisions")
    }

    /**
     * A list module whose entries are pages carrying revisions, not revisions.
     *
     * `allrevisions` and `alldeletedrevisions` both nest what was asked for one level down, so reading their
     * entries as revisions finds nothing.
     */
    private fun revisionsUnder(
        module: String,
        limit: Int?,
        vararg params: Pair<String, String?>,
    ): Flow<Revision> =
        revisionsIn(
            continuation.list(ApiRequest.of("query", "list" to module, *params), module),
            limit,
        )

    private fun revisionsIn(
        pages: Flow<JsonObject>,
        limit: Int?,
        key: String = "revisions",
    ): Flow<Revision> {
        val revisions = flow {
            pages.collect { entry -> entry.array(key).objects().forEach { emit(decoder.decodeRevision(it)) } }
        }
        return revisions.limitedTo(limit)
    }

    override suspend fun contentAt(revision: RevisionId): PageContent? =
        contentsAt(listOf(revision))[revision]

    /**
     * Gathers revisions across batches, since one page can come back in several, each with some of its
     * revisions, when the texts are more than one response holds.
     */
    override suspend fun contentsAt(revisions: Collection<RevisionId>): Map<RevisionId, PageContent> {
        val found = mutableMapOf<RevisionId, PageContent>()
        if (revisions.isEmpty()) return found
        val words = redirects()
        for (batch in revisions.distinct().chunked(batchSize)) {
            continuation
                .pages(
                    ApiRequest.of(
                        "query",
                        "prop" to "revisions",
                        "revids" to batch.joinToString("|") { it.value.toString() },
                        "rvprop" to Registry.REVISIONS_WITH_CONTENT.joined,
                        "rvslots" to "main",
                    )
                )
                .collect { page ->
                    decoder.decodeContents(page) { words.start(it) }.forEach { found[it.revisionId] = it }
                }
        }
        return found
    }

    override suspend fun byId(ids: Collection<RevisionId>): Map<RevisionId, Revision> {
        if (ids.isEmpty()) return emptyMap()

        val found = mutableMapOf<RevisionId, Revision>()
        for (batch in ids.distinct().chunked(batchSize)) {
            continuation
                .pages(
                    ApiRequest.of(
                        "query",
                        "prop" to "revisions",
                        "revids" to batch.joinToString("|") { it.value.toString() },
                        "rvprop" to Registry.REVISIONS.joined,
                    )
                )
                .toList()
                .forEach { entry ->
                    entry.array("revisions").objects().forEach {
                        val revision = decoder.decodeRevision(it)
                        found[revision.id] = revision
                    }
                }
        }
        return found
    }

    override suspend fun compare(from: RevisionId, to: RevisionId): String {
        val response =
            transport
                .call(
                    ApiRequest.of(
                        "compare",
                        "fromrev" to from.value.toString(),
                        "torev" to to.value.toString(),
                    )
                )
                .throwOnError()

        return response.obj("compare")?.string("body").orEmpty()
    }

    /**
     * Sends `suppress=yes` only when [suppress] is set, and otherwise leaves the wiki's own default, which is
     * `nochange` and not the same as `no`.
     */
    override suspend fun revisionDelete(
        page: PageRef,
        revisions: Collection<RevisionId>,
        hide: Set<RevisionPart>,
        show: Set<RevisionPart>,
        reason: String,
        suppress: Boolean,
    ) {
        require(revisions.isNotEmpty()) { "revisionDelete needs at least one revision" }
        require(hide.isNotEmpty() || show.isNotEmpty()) { "revisionDelete must hide or show something" }
        require((hide intersect show).isEmpty()) { "cannot hide and show the same part" }

        tokens.withFreshToken { token ->
            transport
                .call(
                    ApiRequest(
                        buildMap {
                            put("action", "revisiondelete")
                            put("type", "revision")
                            put("target", namespaces.format(page.title))
                            put("ids", revisions.joinToString("|") { it.value.toString() })
                            if (hide.isNotEmpty()) put("hide", hide.joinToString("|") { it.apiValue })
                            if (show.isNotEmpty()) put("show", show.joinToString("|") { it.apiValue })
                            put("reason", reason)
                            if (suppress) put("suppress", "yes")
                            put("assert", "user")
                            put("token", token)
                        },
                        RequestKind.WRITE,
                    )
                )
                .also { it.raiseBadToken() }
                .throwOnError()
        }
    }

    /**
     * Whether [text] starts with one of these spellings, as MediaWiki reads a redirect: past any leading
     * whitespace, the case kept or ignored as each spelling's magic word says.
     */
    private fun MagicWords.start(text: String): Boolean {
        val start = text.trimStart()
        return caseSensitive.any { start.startsWith(it) } ||
            caseInsensitive.any { start.startsWith(it, ignoreCase = true) }
    }

    private companion object {
        const val DEFAULT_BATCH = 50
    }
}

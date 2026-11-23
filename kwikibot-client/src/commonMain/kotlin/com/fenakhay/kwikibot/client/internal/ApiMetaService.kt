package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.raiseBadToken
import com.fenakhay.kwikibot.client.service.MetaService
import com.fenakhay.kwikibot.client.service.TagOperation
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.LanguageInfo
import com.fenakhay.kwikibot.model.TextDirection
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.long
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.decode.strings
import com.fenakhay.kwikibot.protocol.decode.time
import com.fenakhay.kwikibot.protocol.throwOnError
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal class ApiMetaService(
    private val transport: MediaWikiTransport,
    private val tokens: TokenStore,
) : MetaService {

    private val mutex = Mutex()
    private val properties = mutableMapOf<String, JsonElement?>()
    private val messageLock = Mutex()
    private val messageCache = mutableMapOf<Pair<String?, String>, String>()

    /** Read and written only under [mutex], since a bot's transforms ask from several threads at once. */
    override suspend fun property(name: String): JsonElement? = mutex.withLock {
        if (name in properties) return@withLock properties[name]

        val response =
            transport.call(ApiRequest.of("query", "meta" to "siteinfo", "siprop" to name)).throwOnError()

        response.obj("query")?.get(name).also { properties[name] = it }
    }

    /** Read and written only under [messageLock], so callers asking at once make one request between them. */
    override suspend fun messages(
        keys: Collection<String>,
        language: String?,
    ): Map<String, String> {
        if (keys.isEmpty()) return emptyMap()

        return messageLock.withLock { cachedMessages(keys, language) }
    }

    /**
     * The messages for [keys], asking the wiki only for the ones not already held: a bot asking for the same
     * message per page would otherwise ask the wiki per page. A message the wiki does not have comes back
     * flagged rather than omitted, and is left out.
     */
    private suspend fun cachedMessages(keys: Collection<String>, language: String?): Map<String, String> {
        val wanted = keys.distinct()
        val missing = wanted.filter { (language to it) !in messageCache }

        if (missing.isNotEmpty()) {
            val response =
                transport
                    .call(
                        ApiRequest.of(
                            "query",
                            "meta" to "allmessages",
                            "ammessages" to missing.joinToString("|"),
                            "amlang" to language,
                        )
                    )
                    .throwOnError()

            response.obj("query")?.array("allmessages").objects().forEach { message ->
                val name = message.string("name") ?: return@forEach
                if (message.containsKey("missing")) return@forEach
                message.string("content")?.let { messageCache[language to name] = it }
            }
        }

        return wanted.mapNotNull { key -> messageCache[language to key]?.let { key to it } }.toMap()
    }

    override suspend fun message(key: String, language: String?): String? =
        messages(listOf(key), language)[key]

    override suspend fun magicWords(): Map<String, List<String>> =
        (property("magicwords") as? JsonArray).objects().associate { word ->
            word.string("name").orEmpty() to word.array("aliases").strings()
        }

    /** Read from an object keyed by code, not the array every other list module answers with. */
    override suspend fun languages(codes: Collection<LangCode>): Map<LangCode, LanguageInfo> {
        val response =
            transport
                .call(
                    ApiRequest.of(
                        "query",
                        "meta" to "languageinfo",
                        "licode" to codes.takeIf { it.isNotEmpty() }?.joinToString("|") { it.code },
                        "liprop" to "code|name|autonym|dir|fallbacks|bcp47",
                    )
                )
                .throwOnError()

        val block = response.obj("query")?.obj("languageinfo") ?: return emptyMap()

        return block.keys
            .mapNotNull { code ->
                val entry = block.obj(code) ?: return@mapNotNull null
                LangCode(code) to
                    LanguageInfo(
                        code = LangCode(code),
                        name = entry.string("name").orEmpty(),
                        autonym = entry.string("autonym").orEmpty(),
                        direction = TextDirection.of(entry.string("dir")),
                        fallbacks = entry.array("fallbacks").strings().map { LangCode(it) },
                        bcp47 = entry.string("bcp47")?.takeIf { it.isNotEmpty() },
                    )
            }
            .toMap()
    }

    override suspend fun statistics(): Map<String, Long> {
        val counts = property("statistics") as? JsonObject ?: return emptyMap()
        return counts.keys.mapNotNull { key -> counts.long(key)?.let { key to it } }.toMap()
    }

    override suspend fun applyTags(
        add: Set<String>,
        remove: Set<String>,
        revisions: Collection<Long>,
        recentChanges: Collection<Long>,
        logEntries: Collection<Long>,
        reason: String,
    ) {
        require(add.isNotEmpty() || remove.isNotEmpty()) { "applyTags must add or remove a tag" }
        require(revisions.isNotEmpty() || recentChanges.isNotEmpty() || logEntries.isNotEmpty()) {
            "applyTags needs revisions, recentChanges or logEntries to tag"
        }

        write {
            put("action", "tag")
            if (add.isNotEmpty()) put("add", add.joinToString("|"))
            if (remove.isNotEmpty()) put("remove", remove.joinToString("|"))
            if (revisions.isNotEmpty()) put("revid", revisions.joinToString("|"))
            if (recentChanges.isNotEmpty()) put("rcid", recentChanges.joinToString("|"))
            if (logEntries.isNotEmpty()) put("logid", logEntries.joinToString("|"))
            put("reason", reason)
        }
    }

    override suspend fun manageTag(tag: String, operation: TagOperation, reason: String) {
        write {
            put("action", "managetags")
            put("operation", operation.apiValue)
            put("tag", tag)
            put("reason", reason)
        }
    }

    override suspend fun serverTime(): Instant =
        transport
            .call(ApiRequest(mapOf("action" to "query", "curtimestamp" to "1"), cacheable = false))
            .throwOnError()
            .time("curtimestamp")
            ?: throw WikiError.Api("nocurtimestamp", "the wiki answered with no time", "query")

    private suspend fun write(params: MutableMap<String, String>.() -> Unit) {
        tokens.withFreshToken { token ->
            transport
                .call(
                    ApiRequest(
                        buildMap {
                            params()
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
}

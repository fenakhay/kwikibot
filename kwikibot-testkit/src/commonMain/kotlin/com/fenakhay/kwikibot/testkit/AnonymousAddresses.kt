package com.fenakhay.kwikibot.testkit

import io.ktor.http.ContentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a recording writes, and tells the client, in place of the address an anonymous session came from. */
internal const val ANONYMOUS_ADDRESS: String = "192.0.2.1"

/**
 * The addresses a recording has seen anonymous sessions named by, and the answers it hides them in.
 *
 * MediaWiki names an anonymous session by the address it came from, as `meta=userinfo` answers `{"name":
 * "203.0.113.7", "anon": true}`, and that address may come back in any later answer, as the author of an
 * edit. Every answer is passed on to the client with each address seen so far replaced by
 * [ANONYMOUS_ADDRESS], so the client never learns it and sends nothing on replay that it did not send while
 * recording. Not thread-safe; the cassette holds its lock around [disguised].
 */
internal class AnonymousAddresses {
    private val seen = mutableSetOf<String>()

    /** [bytes], an answer of [type], with every address seen so far, its own included, replaced. */
    fun disguised(bytes: ByteArray, type: ContentType?): ByteArray {
        if (type?.contentSubtype?.contains("json") != true) return bytes
        val json = runCatching { Json.parseToJsonElement(bytes.decodeToString()) }.getOrNull() ?: return bytes
        learn(json)
        if (seen.isEmpty()) return bytes
        val replaced = replaced(json)
        return if (replaced == json) bytes else replaced.toString().encodeToByteArray()
    }

    private fun learn(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                anonymousName(element["userinfo"] as? JsonObject)?.let { seen += it }
                element.values.forEach(::learn)
            }
            is JsonArray -> element.forEach(::learn)
            else -> Unit
        }
    }

    /** The address [user] names an anonymous session by, unless it is not one or is hidden already. */
    private fun anonymousName(user: JsonObject?): String? {
        if (user == null || !isAnonymous(user)) return null
        val name = (user["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return name?.takeIf { it != ANONYMOUS_ADDRESS }
    }

    private fun isAnonymous(user: JsonObject): Boolean {
        val anon = user["anon"] as? JsonPrimitive ?: return false
        return anon.isString || anon.content != "false"
    }

    private fun replaced(element: JsonElement): JsonElement =
        when (element) {
            is JsonObject -> JsonObject(element.mapValues { replaced(it.value) })
            is JsonArray -> JsonArray(element.map(::replaced))
            is JsonPrimitive ->
                if (element.isString && element.content in seen) JsonPrimitive(ANONYMOUS_ADDRESS) else element
        }
}

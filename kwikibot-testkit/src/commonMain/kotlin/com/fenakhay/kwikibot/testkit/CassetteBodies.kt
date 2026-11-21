package com.fenakhay.kwikibot.testkit

import io.ktor.http.ContentType
import kotlin.io.encoding.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** What a token that was a secret becomes. It keeps the suffix MediaWiki ends every token with. */
internal const val REDACTED_TOKEN: String = "[redacted]+\\"

/** What a password becomes. */
internal const val REDACTED: String = "[redacted]"

/** What MediaWiki hands an anonymous session in place of a token: no secret, so it is kept. */
private const val ANONYMOUS_TOKEN = "+\\"

/** [bytes] as the file holds a body of [type]: JSON as JSON, other text as text, the rest as base64. */
internal fun bodyOf(bytes: ByteArray, type: ContentType?): Pair<String, JsonElement>? {
    if (bytes.isEmpty()) return null
    val text =
        if (type == null || type.isText()) {
            runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
        } else {
            null
        }
    if (text == null) return "base64" to JsonPrimitive(Base64.encode(bytes))
    val json = if (type?.contentSubtype?.contains("json") == true) parsedOrNull(text) else null
    return if (json != null) "json" to redacted(json) else "text" to JsonPrimitive(text)
}

private fun parsedOrNull(text: String): JsonElement? = runCatching {
    Json.parseToJsonElement(text)
}
    .getOrNull()

private fun ContentType.isText(): Boolean =
    contentType == "text" || TEXT_SUBTYPES.any { it in contentSubtype }

private val TEXT_SUBTYPES = listOf("json", "xml", "javascript", "x-www-form-urlencoded")

/** The bytes of a body the file holds as [body]. */
internal fun bytesOf(body: Pair<String, JsonElement>?): ByteArray =
    when (body?.first) {
        null -> ByteArray(0)
        "json" -> body.second.toString().encodeToByteArray()
        "text" -> body.second.jsonPrimitive.content.encodeToByteArray()
        else -> Base64.decode(body.second.jsonPrimitive.content)
    }

/** [element] with every token and password in it replaced, however deep. */
internal fun redacted(element: JsonElement): JsonElement =
    when (element) {
        is JsonObject -> JsonObject(element.mapValues { [name, value] -> redactedField(name, value) })
        is JsonArray -> JsonArray(element.map(::redacted))
        else -> element
    }

private fun redactedField(name: String, value: JsonElement): JsonElement =
    when {
        value !is JsonPrimitive || !value.isString -> redacted(value)
        isToken(name) && value.content != ANONYMOUS_TOKEN -> JsonPrimitive(REDACTED_TOKEN)
        isPassword(name) -> JsonPrimitive(REDACTED)
        else -> value
    }

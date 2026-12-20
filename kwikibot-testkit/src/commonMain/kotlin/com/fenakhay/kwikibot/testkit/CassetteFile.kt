package com.fenakhay.kwikibot.testkit

import io.ktor.util.sha256
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** One request a [Cassette] holds, and the answer it got. */
internal class Interaction(val request: RecordedRequest, val response: RecordedResponse)

/**
 * A request as a cassette compares it: two requests are the same when these are.
 *
 * @param method the HTTP method, such as `GET`.
 * @param url the scheme, host, port unless it is the scheme's own, and path, without the query.
 * @param params the parameters of the query, the form and the multipart fields, sorted, leaving out the ones
 *   [isIgnored] names.
 * @param parts the files of a multipart body.
 * @param body the text of a body that is neither a form nor multipart, such as a JSON one.
 */
internal data class RecordedRequest(
    val method: String,
    val url: String,
    val params: List<Pair<String, String>>,
    val parts: List<RecordedPart> = emptyList(),
    val body: String? = null,
)

/** A file sent in a multipart body, by everything but its bytes. */
internal data class RecordedPart(val name: String, val fileName: String, val size: Long, val sha256: String)

/**
 * An answer as a cassette keeps it.
 *
 * @param status the HTTP status.
 * @param headers the headers the client reads, `Location` and `Retry-After`, where they were sent.
 * @param contentType the content type, or `null` when none was sent.
 * @param body the body as the file holds it: under `json`, `text` or `base64`, or `null` for none.
 */
internal class RecordedResponse(
    val status: Int,
    val headers: List<Pair<String, String>>,
    val contentType: String?,
    val body: Pair<String, JsonElement>?,
)

/** The version of the file format, written into every file and checked on reading one. */
private const val FORMAT = 1

@OptIn(ExperimentalSerializationApi::class)
private val PRETTY = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
}

/** [interactions] as the text of a cassette file. */
internal fun encodeCassette(interactions: List<Interaction>): String =
    PRETTY.encodeToString(
        JsonElement.serializer(),
        buildJsonObject {
            put("format", FORMAT)
            put("interactions", JsonArray(interactions.map(::encodeInteraction)))
        },
    ) + "\n"

private fun encodeInteraction(interaction: Interaction): JsonObject {
    val request = interaction.request
    val response = interaction.response
    return buildJsonObject {
        put(
            "request",
            buildJsonObject {
                put("method", request.method)
                put("url", request.url)
                put("params", encodeParams(request.params))
                if (request.parts.isNotEmpty()) put("parts", JsonArray(request.parts.map(::encodePart)))
                request.body?.let { put("body", it) }
            },
        )
        put(
            "response",
            buildJsonObject {
                put("status", response.status)
                if (response.headers.isNotEmpty()) {
                    put(
                        "headers",
                        buildJsonObject { response.headers.forEach { [name, value] -> put(name, value) } },
                    )
                }
                response.contentType?.let { put("contentType", it) }
                response.body?.let { [kind, value] -> put(kind, value) }
            },
        )
    }
}

/** Parameters by name, a name sent more than once holding each of its values in an array. */
private fun encodeParams(params: List<Pair<String, String>>): JsonObject = buildJsonObject {
    params.groupBy({ it.first }, { it.second }).forEach { [name, values] ->
        val only = values.singleOrNull()
        put(name, if (only == null) JsonArray(values.map(::JsonPrimitive)) else JsonPrimitive(only))
    }
}

private fun encodePart(part: RecordedPart): JsonObject = buildJsonObject {
    put("name", part.name)
    put("fileName", part.fileName)
    put("size", part.size)
    put("sha256", part.sha256)
}

/**
 * The interactions in the [text] of a cassette file, read from [source].
 *
 * @throws IllegalArgumentException when [text] is not a cassette this version reads.
 */
internal fun decodeCassette(text: String, source: String): List<Interaction> {
    val read = runCatching {
        val root = Json.parseToJsonElement(text).jsonObject
        val format = root.getValue("format").jsonPrimitive.int
        check(format == FORMAT) { "it is in format $format, and this version reads format $FORMAT" }
        root.getValue("interactions").jsonArray.map { decodeInteraction(it.jsonObject) }
    }
    return read.getOrElse { throw IllegalArgumentException("$source is not a cassette: ${it.message}", it) }
}

private fun decodeInteraction(entry: JsonObject): Interaction {
    val request = entry.getValue("request").jsonObject
    val response = entry.getValue("response").jsonObject
    val body = BODY_KINDS.firstOrNull { it in response }
    return Interaction(
        RecordedRequest(
            request.string("method"),
            request.string("url"),
            request.getValue("params").jsonObject.flatMap { [name, value] ->
                val values = value as? JsonArray ?: listOf(value)
                values.map { name to it.jsonPrimitive.content }
            },
            request["parts"]?.let { parts -> parts.jsonArray.map { decodePart(it.jsonObject) } }.orEmpty(),
            request["body"]?.let { it.jsonPrimitive.content },
        ),
        RecordedResponse(
            response.getValue("status").jsonPrimitive.int,
            response["headers"]
                ?.let { headers ->
                    headers.jsonObject.map { [name, value] -> name to value.jsonPrimitive.content }
                }
                .orEmpty(),
            response["contentType"]?.let { it.jsonPrimitive.content },
            body?.let { it to response.getValue(it) },
        ),
    )
}

private val BODY_KINDS = listOf("json", "text", "base64")

private fun decodePart(part: JsonObject): RecordedPart =
    RecordedPart(
        part.string("name"),
        part.string("fileName"),
        part.getValue("size").jsonPrimitive.long,
        part.string("sha256"),
    )

private fun JsonObject.string(name: String): String = getValue(name).jsonPrimitive.content

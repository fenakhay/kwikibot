package com.fenakhay.kwikibot.testkit

import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.hostWithPortIfSpecified
import io.ktor.http.parseQueryString
import io.ktor.util.flattenEntries
import io.ktor.util.sha256
import kotlinx.serialization.json.Json

private val IGNORED = setOf("maxlag", "origin", "curtimestamp")

private val PASSWORDS = setOf("password", "lgpassword", "retype", "oldpassword", "sessionid")
private val CRLF = "\r\n".encodeToByteArray()

private val BLANK_LINE = "\r\n\r\n".encodeToByteArray()

/** Whether [name] is that of a token, as every name ending in `token` is. */
internal fun isToken(name: String): Boolean = name.endsWith("token", ignoreCase = true)

/** Whether [name] is that of a password. */
internal fun isPassword(name: String): Boolean = name.lowercase() in PASSWORDS

/** Whether the parameter [name] is left out of what a request is compared by, and out of the file. */
internal fun isIgnored(name: String): Boolean = name in IGNORED || isToken(name) || isPassword(name)

/** [request] as a cassette compares it, with [body] the bytes it sends. */
internal fun recordedRequestOf(request: HttpRequestData, body: ByteArray): RecordedRequest {
    val url = request.url
    val form = formOf(body, request.body.contentType)
    val params =
        (url.parameters.flattenEntries() + form.fields)
            .filterNot { isIgnored(it.first) }
            .sortedWith(compareBy({ it.first }, { it.second }))
    return RecordedRequest(
        request.method.value,
        "${url.protocol.name}://${url.hostWithPortIfSpecified}${url.encodedPath}",
        params,
        form.parts,
        form.text,
    )
}

/** What a body sends: the fields of a form, the files of a multipart body, or the text of any other. */
private class Form(
    val fields: List<Pair<String, String>> = emptyList(),
    val parts: List<RecordedPart> = emptyList(),
    val text: String? = null,
)

private fun formOf(body: ByteArray, type: ContentType?): Form =
    when {
        body.isEmpty() -> Form()
        type?.match(ContentType.Application.FormUrlEncoded) == true ->
            Form(parseQueryString(body.decodeToString()).flattenEntries())
        type?.match(ContentType.MultiPart.FormData) == true ->
            multipartOf(body, type.parameter("boundary").orEmpty())
        else -> Form(text = textOf(body, type))
    }

/**
 * A body that is neither a form nor multipart, as the file keeps it: JSON with every token and password in it
 * redacted, as an answer's are, and any other text as it is.
 */
private fun textOf(body: ByteArray, type: ContentType?): String {
    val text = body.decodeToString()
    if (type?.contentSubtype?.contains("json") != true) return text
    return runCatching { redacted(Json.parseToJsonElement(text)).toString() }.getOrDefault(text)
}

/**
 * The fields and files of a multipart body. A part whose disposition names a file is a file, and is kept as
 * its size and hash; any other is a field.
 */
private fun multipartOf(body: ByteArray, boundary: String): Form {
    val delimiter = "--$boundary".encodeToByteArray()
    val fields = mutableListOf<Pair<String, String>>()
    val parts = mutableListOf<RecordedPart>()
    var at = body.indexOf(delimiter, 0)
    while (at >= 0) {
        val start = at + delimiter.size + CRLF.size
        val next = body.indexOf(delimiter, start)
        if (next < 0) break
        val segment = body.copyOfRange(start, next - CRLF.size)
        val split = segment.indexOf(BLANK_LINE, 0)
        val headers = segment.copyOfRange(0, split).decodeToString().lines()
        val content = segment.copyOfRange(split + BLANK_LINE.size, segment.size)
        val disposition =
            ContentDisposition.parse(
                headers
                    .filter { it.startsWith(DISPOSITION, ignoreCase = true) }
                    .joinToString("; ") { it.substring(DISPOSITION.length).trim() }
            )
        val name = disposition.parameter(ContentDisposition.Parameters.Name).orEmpty()
        val fileName = disposition.parameter(ContentDisposition.Parameters.FileName)
        if (fileName == null) {
            fields += name to content.decodeToString()
        } else {
            parts += RecordedPart(name, fileName, content.size.toLong(), sha256(content).toHexString())
        }
        at = next
    }
    return Form(fields, parts)
}

private const val DISPOSITION = "Content-Disposition:"

private fun ByteArray.indexOf(target: ByteArray, from: Int): Int {
    for (index in from..size - target.size) {
        if (target.indices.all { this[index + it] == target[it] }) return index
    }
    return -1
}

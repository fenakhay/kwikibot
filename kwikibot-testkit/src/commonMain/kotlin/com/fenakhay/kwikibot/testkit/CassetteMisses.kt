package com.fenakhay.kwikibot.testkit

private const val LONGEST_VALUE = 60

/**
 * Why [asked] has no answer among the [recorded] requests of the cassette at [source]: that each of its
 * answers was used, or which recorded request is nearest to it and how they differ.
 */
internal fun missed(asked: RecordedRequest, recorded: List<RecordedRequest>, source: String): String {
    val times = recorded.count { it == asked }
    if (times > 0) {
        return "${describe(asked)} was recorded $times time(s) in $source, and every answer to it was used"
    }
    val nearest =
        recorded.distinct().minByOrNull { differences(asked, it).size }
            ?: return "${describe(asked)} has no recorded answer: $source records no requests"
    return "${describe(asked)} has no recorded answer in $source. The nearest recorded request, " +
        "${describe(nearest)}, differs in ${differences(asked, nearest).joinToString(", ")}"
}

/** What tells [a] and [b] apart: `method`, `url`, the name of each parameter, `parts` and `body`. */
private fun differences(a: RecordedRequest, b: RecordedRequest): List<String> = buildList {
    if (a.method != b.method) add("method")
    if (a.url != b.url) add("url")
    val names = (a.params + b.params).map { it.first }.distinct()
    names.filter { name -> a.valuesOf(name) != b.valuesOf(name) }.forEach { add(it) }
    if (a.parts != b.parts) add("parts")
    if (a.body != b.body) add("body")
}

private fun RecordedRequest.valuesOf(name: String): List<String> =
    params.filter { it.first == name }.map { it.second }

/** [request] in one line, each long value cut short. */
private fun describe(request: RecordedRequest): String = buildString {
    append(request.method).append(' ').append(request.url)
    if (request.params.isNotEmpty()) {
        append('?')
        append(request.params.joinToString("&") { [name, value] -> "$name=${value.shortened()}" })
    }
    request.parts.forEach { append(" [${it.name}: ${it.fileName}, ${it.size} bytes]") }
    request.body?.let { append(" body ").append(it.shortened()) }
}

private fun String.shortened(): String = if (length > LONGEST_VALUE) take(LONGEST_VALUE) + "…" else this

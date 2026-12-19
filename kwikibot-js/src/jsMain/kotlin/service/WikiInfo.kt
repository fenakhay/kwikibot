import kotlin.js.Date

/** [params] as `action=...` parameters, as `wiki.call` documents. */
internal fun apiParameters(params: Record<String, ApiValue>): Map<String, String> =
    params.toMap().mapNotNull { [name, value] -> apiValue(name, value)?.let { name to it } }.toMap()

private fun apiValue(name: String, value: Any?): String? =
    when (value) {
        null,
        false -> null
        true -> "1"
        is String -> value
        is Number -> value.toString()
        is Date -> value.toISOString()
        is Array<*> -> value.joinToString("|") { requireNotNull(apiValue(name, it)) { noValue(name) } }
        else -> throw IllegalArgumentException(noValue(name))
    }

private fun noValue(name: String): String =
    "parameter '$name' has to be a string, a number, a boolean, a date or an array of those"

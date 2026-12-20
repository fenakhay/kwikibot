package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.wikibase.value.EntityId
import kotlin.text.unicode.CodePoint
import kotlin.text.unicode.ExperimentalUnicodeApi
import kotlin.text.unicode.toCodePoint
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The [ConstraintStatus] as `wbcheckconstraints` spells it: `BAD_PARAMETERS` is `bad-parameters`. */
internal val ConstraintStatus.wireName: String
    get() = name.lowercase().replace('_', '-')

/**
 * Reads what `wbcheckconstraints` answers.
 *
 * The answer nests results where they were found: by entity, then by the statement's property, the statement,
 * and then the main snak, a qualifier by its property, or a reference and its snaks by their property. A
 * statement with nothing to report still has its place, with no results, and PHP writes an empty map as an
 * empty list, which is what the module itself is when no statement asked for was found.
 */
internal object ConstraintDecoder {

    /** Each entity the answer names, with each of its statements checked, in order, and their results. */
    fun decode(response: JsonObject): Map<String, Map<String, List<ConstraintResult>>> =
        response.obj(MODULE).orEmpty().mapValues { [_, entity] ->
            statementsOf((entity as? JsonObject)?.obj("claims"))
        }

    private fun statementsOf(claims: JsonObject?): Map<String, List<ConstraintResult>> = buildMap {
        for ([property, statements] in claims.orEmpty()) {
            for (statement in statements.listed()) {
                val id = statement.required("id")
                put(id, resultsOf(statement, id, EntityId(property)))
            }
        }
    }

    private fun resultsOf(statement: JsonObject, id: String, property: EntityId): List<ConstraintResult> =
        buildList {
            fun read(snak: JsonObject, place: ConstraintPlace, snakProperty: EntityId) {
                snak.array("results").objects().forEach { add(result(it, id, property, place, snakProperty)) }
            }

            statement.obj("mainsnak")?.let { read(it, ConstraintPlace.MAIN, property) }
            for ([qualifier, snaks] in statement.obj("qualifiers").orEmpty()) {
                snaks.listed().forEach { read(it, ConstraintPlace.QUALIFIER, EntityId(qualifier)) }
            }
            for (reference in statement.array("references").objects()) {
                for ([snakProperty, snaks] in reference.obj("snaks").orEmpty()) {
                    snaks.listed().forEach { read(it, ConstraintPlace.REFERENCE, EntityId(snakProperty)) }
                }
            }
        }

    private fun result(
        result: JsonObject,
        statementId: String,
        property: EntityId,
        place: ConstraintPlace,
        snakProperty: EntityId,
    ): ConstraintResult {
        val constraint = result.obj("constraint") ?: malformed("constraint")
        return ConstraintResult(
            statementId = statementId,
            property = property,
            place = place,
            snakProperty = result.string("property")?.let(::EntityId) ?: snakProperty,
            status = statusOf(result.string("status")),
            constraint =
                Constraint(
                    id = constraint.required("id"),
                    type = EntityId(constraint.required("type")),
                    typeLabel = constraint.string("typeLabel"),
                    link = constraint.string("link"),
                ),
            message = result.string("message-html")?.let(::plainText),
        )
    }

    private fun statusOf(value: String?): ConstraintStatus =
        ConstraintStatus.entries.firstOrNull { it.wireName == value } ?: ConstraintStatus.UNKNOWN

    private fun JsonObject.required(key: String): String = string(key) ?: malformed(key)

    private fun JsonElement.listed(): List<JsonObject> = (this as? JsonArray).objects()

    private fun malformed(key: String): Nothing =
        throw WikiError.Api(
            "badconstraintresult",
            "$MODULE answered without '$key' where it always has one",
            MODULE,
        )

    /** The module's name, which is also where its answer is. */
    const val MODULE = "wbcheckconstraints"
}

/**
 * [html] as plain text: the items of a list joined with commas, every other tag taken out, and then its
 * character references decoded.
 *
 * The markup is taken out first, so that an escaped `&lt;` in the text comes back as the `<` it stands for
 * rather than being read as the start of a tag. MediaWiki escapes every `<` in text, so what is left between
 * `<` and `>` is always a tag.
 */
internal fun plainText(html: String): String = decodeReferences(withoutTags(html)).trim()

/**
 * [html] with its tags taken out and each `</li>` that another `<li>` follows written as `, `, in one pass: a
 * regex over a run of `<` with no `>` would take time that grows with the square of its length.
 */
private fun withoutTags(html: String): String = buildString {
    var index = 0
    var afterItem = -1
    while (index < html.length) {
        var open = html.indexOf('<', index)
        if (open < 0) open = html.length
        val close = if (open < html.length) html.indexOf('>', open) else -1
        val text = html.substring(index, if (close < 0) html.length else open)
        if (afterItem >= 0 && text.isNotBlank()) afterItem = -1
        append(text)
        if (close < 0) {
            index = html.length
        } else {
            val tag = html.substring(open + 1, close)
            when {
                tag.equals("/li", ignoreCase = true) -> afterItem = length
                afterItem >= 0 && ITEM_OPEN.matches(tag) -> {
                    setLength(afterItem)
                    append(", ")
                    afterItem = -1
                }
                else -> afterItem = -1
            }
            index = close + 1
        }
    }
}

private fun decodeReferences(text: String): String =
    if ('&' !in text) {
        text
    } else {
        REFERENCE.replace(text) { match ->
            val body = match.groupValues[1]
            when {
                body.startsWith("#x") || body.startsWith("#X") -> character(body.drop(2), HEX) ?: match.value
                body.startsWith("#") -> character(body.drop(1), DECIMAL) ?: match.value
                else -> NAMED[body] ?: match.value
            }
        }
    }

/**
 * The character [digits] number in [radix], or `null` when no character has that number. Digits carry no
 * sign, so the number is never below the first character's.
 */
@OptIn(ExperimentalUnicodeApi::class)
private fun character(digits: String, radix: Int): String? {
    val code = digits.toIntOrNull(radix) ?: return null
    return if (code <= CodePoint.MAX_VALUE.code) code.toCodePoint().toString() else null
}

private val ITEM_OPEN = Regex("""li([\s/][\s\S]*)?""", RegexOption.IGNORE_CASE)

internal val REFERENCE = Regex("""&(#[xX][0-9a-fA-F]{1,8}|#[0-9]{1,10}|[a-zA-Z]{2,8});""")

private val NAMED =
    mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")

private const val HEX = 16

private const val DECIMAL = 10

package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.protocol.ApiFailure
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.wikibase.value.EntityId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A write Wikibase refused because it would make this entity clash with another: two items linked to the same
 * page, or two with the same label and description.
 *
 * Still the [WikiError.Api] it arrived as, with the [code] Wikibase gave the write, `failed-save` or
 * `modification-failed`, so code that catches API errors by their code sees it as before. What this adds is
 * which rule was broken, [messageKey], and the entity the write clashed with, [other], which is usually the
 * one to merge with or to link instead.
 *
 * Not sealed: more kinds of conflict may be told apart later, and a `when` over them should have an `else`.
 *
 * @param code the code of the refused write.
 * @param info Wikibase's own text for it.
 * @param module the module that refused it.
 * @param messageKey the message naming the rule broken, such as `wikibase-validator-sitelink-conflict`.
 * @param other the entity already holding what the write wanted, or `null` when Wikibase did not name it, as
 *   it does not when that entity is hidden from this account.
 */
public abstract class EntityConflict(
    code: String,
    info: String,
    module: String?,
    /** The message naming the rule broken, such as `wikibase-validator-sitelink-conflict`. */
    public val messageKey: String,
    /** The entity already holding what the write wanted, or `null` when Wikibase did not name it. */
    public val other: EntityId?,
) : WikiError.Api(code, info, module)

/**
 * A sitelink the write would add is already on [other]: a page can be linked from one item only.
 *
 * Usually the two items are about the same thing, and the answer is a merge rather than a second link.
 */
public class SiteLinkConflict(
    code: String,
    info: String,
    module: String?,
    messageKey: String,
    other: EntityId?,
) : EntityConflict(code, info, module, messageKey, other)

/**
 * A label the write would set clashes with [other]'s: an item's label and description together, or a
 * property's label alone, have to be unique in a language.
 */
public class LabelConflict(
    code: String,
    info: String,
    module: String?,
    messageKey: String,
    other: EntityId?,
) : EntityConflict(code, info, module, messageKey, other)

/**
 * Reading a conflict out of a refused write.
 *
 * Wikibase reports a broken uniqueness rule under the write's own code, `failed-save` and the like. With
 * `errorformat=plaintext`, which this library sends, the rule's message is an entry of its own in `errors`,
 * coded with the message's key, and the first entry's `data.messages` lists every message with its
 * parameters. Both are read, so a response missing one still gives up the conflict.
 */
internal object EntityConflicts {

    private const val SITE_LINK = "wikibase-validator-sitelink-conflict"

    private val LABELS =
        setOf("wikibase-validator-label-with-description-conflict", "wikibase-validator-label-conflict")

    /**
     * An entity id inside a link, `[[Q42|Q42]]` or `[[Property:P31|P31]]`, which is how Wikibase names one.
     */
    private val LINKED_ID = Regex("""\[\[(?:[^|\]]*:)?([QPL][1-9][0-9]*)\|""")

    private val BARE_ID = Regex("""\b([QPL][1-9][0-9]*)\b""")

    /** The conflict [failure] reports, or `null` when it is about something else. */
    fun from(response: JsonObject, failure: ApiFailure): EntityConflict? {
        val messages = messagesOf(response)
        val key = messages.map { it.first }.firstOrNull(::isConflict) ?: return null
        val other =
            if (key.endsWith(HIDDEN)) null
            else otherIn(messages.filter { it.first == key }.flatMap { it.second })
        return if (key.startsWith(SITE_LINK)) {
            SiteLinkConflict(failure.code, failure.text, failure.module, key, other)
        } else {
            LabelConflict(failure.code, failure.text, failure.module, key, other)
        }
    }

    private const val HIDDEN = "-unknown"

    private fun isConflict(key: String): Boolean = key.startsWith(SITE_LINK) || key in LABELS

    /**
     * Every message the response names, with the texts it can be read from: the parameters `data.messages`
     * gives it, and the error entry's text for a message that is an entry of its own. The legacy error format
     * lists the messages on its one `error`.
     */
    private fun messagesOf(response: JsonObject): List<Pair<String, List<String>>> {
        val errors = response.array("errors").objects()
        val listed =
            (errors.map { it.obj("data") } + response.obj("error")).flatMap { holder ->
                holder?.array("messages").objects().mapNotNull { message ->
                    message.string("name")?.let { it to texts(message["parameters"]) }
                }
            }
        val entries = errors.mapNotNull { error ->
            error.string("code")?.let { it to listOfNotNull(error.string("text")) }
        }
        return listed + entries
    }

    private fun texts(parameters: JsonElement?): List<String> =
        (parameters as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()

    /**
     * The entity [texts] name: the first in a link, since a label or a page title may look like an id itself,
     * or else the last id of the last text that has one, which is where a sentence naming the other entity
     * ends.
     */
    private fun otherIn(texts: List<String>): EntityId? {
        val linked = texts.firstNotNullOfOrNull { LINKED_ID.find(it)?.groupValues?.get(1) }
        val bare =
            texts.lastOrNull(BARE_ID::containsMatchIn)?.let { BARE_ID.findAll(it).last().groupValues[1] }
        return (linked ?: bare)?.let(::EntityId)
    }
}

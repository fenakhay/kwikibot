package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.readText
import kotlin.time.Clock
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

/**
 * What `state.json` says about a run's state: the wiki it belongs to once a run has bound it, the version of
 * the bot it is for, and when it was made, as an ISO 8601 instant.
 */
internal data class StateHeader(val wiki: String?, val version: String?, val created: String) {

    /** Writes this to [directory]'s `state.json`, through a file beside it so a reader never sees half. */
    fun write(directory: Path) {
        val written = buildJsonObject {
            wiki?.let { put("wiki", JsonPrimitive(it)) }
            version?.let { put("version", JsonPrimitive(it)) }
            put("created", JsonPrimitive(created))
        }
        val partial = Path(directory, "$FILE.partial")
        SystemFileSystem.sink(partial).buffered().use { it.writeString(written.toString() + "\n") }
        SystemFileSystem.atomicMove(partial, Path(directory, FILE))
    }

    companion object {
        const val FILE = "state.json"

        /** A header for a state made now, bound to no wiki yet. */
        fun fresh(version: String?): StateHeader = StateHeader(null, version, Clock.System.now().toString())

        /**
         * What [directory]'s `state.json` says, or `null` when there is none.
         *
         * @throws IllegalStateException if there is one that is not a header.
         */
        fun read(directory: Path): StateHeader? {
            val file = Path(directory, FILE)
            if (!SystemFileSystem.exists(file)) return null
            val json =
                try {
                    Json.parseToJsonElement(file.readText()) as? JsonObject
                } catch (e: SerializationException) {
                    throw IllegalStateException("$file is not the header of a run state", e)
                }
            checkNotNull(json) { "$file is not the header of a run state" }
            fun field(name: String): String? = (json[name] as? JsonPrimitive)?.contentOrNull
            return StateHeader(field("wiki"), field("version"), field("created").orEmpty())
        }
    }
}

/** The line `saves.jsonl` keeps for [outcome], an edit saved to the page titled [title]. */
internal fun saveRecord(title: String, outcome: PageOutcome.Saved): String = buildJsonObject {
    put("title", JsonPrimitive(title))
    put("namespace", JsonPrimitive(outcome.ref.title.namespace.id))
    put("text", JsonPrimitive(outcome.ref.title.text))
    put("revision", JsonPrimitive(outcome.revision.value))
    outcome.previousRevision?.let { put("previous", JsonPrimitive(it.value)) }
    outcome.edit?.let { put("summary", JsonPrimitive(it.summary)) }
}
    .toString()

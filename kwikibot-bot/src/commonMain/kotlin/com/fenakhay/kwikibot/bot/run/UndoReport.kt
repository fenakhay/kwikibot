package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * What undoing a run came to, or would come to in a dry run.
 *
 * @property undone the pages put back as they were before the run.
 * @property pending the pages a run told to save would put back.
 * @property editedSince the pages somebody edited after the run, left alone so their edit is not undone too.
 * @property created the pages the run created, which only deleting them would undo.
 * @property gone the pages no longer there to undo, deleted or moved since.
 * @property refused the pages the wiki would not undo, with what it said.
 * @property stopped whether the stop policy stopped the undoing before every page was done.
 */
public data class UndoReport(
    val undone: List<PageRef> = emptyList(),
    val pending: List<PageRef> = emptyList(),
    val editedSince: List<PageRef> = emptyList(),
    val created: List<PageRef> = emptyList(),
    val gone: List<PageRef> = emptyList(),
    val refused: List<Pair<PageRef, String>> = emptyList(),
    val stopped: Boolean = false,
) {
    /** Whether every page the run saved is put back, or would be. */
    public val clean: Boolean
        get() = editedSince.isEmpty() && created.isEmpty() && gone.isEmpty() && refused.isEmpty() && !stopped
}

/**
 * Undoes the edits a run into [state] saved, from what its `saves.jsonl` recorded: a dry run unless [save].
 *
 * Each page is put back with the wiki's undo, newest of the run's edits to it first. A page somebody edited
 * after the run is left alone, since undoing the run's edit would undo theirs or fail to apply, unless
 * [merge] says to try anyway, and then the wiki merges the undo if it can and refuses it if it cannot. A page
 * the run created is listed, not deleted.
 *
 * @param state the run's state directory.
 * @param save whether to undo; without it, nothing is sent and the report says what would be.
 * @param merge whether to try undoing pages edited since.
 * @param summary the edit summary of each undo.
 * @param stopPolicy checked before each undo is sent.
 * @throws IllegalArgumentException when [state] holds no record of saved edits, or its `state.json` says it
 *   belongs to another wiki than this one, since its pages are known only by title. A directory written
 *   before `state.json` existed says nothing, and is undone on whichever wiki is given.
 */
public suspend fun Wiki.undoRun(
    state: Path,
    save: Boolean = false,
    merge: Boolean = false,
    summary: String = "Undoing an earlier bot run",
    stopPolicy: StopPolicy = StopPolicy.NONE,
): UndoReport {
    val file = Path(state, SAVES_FILE)
    require(SystemFileSystem.exists(file)) { "$state holds no saves.jsonl: no run recorded saving into it" }
    val bound = StateHeader.read(state)?.wiki
    require(bound == null || bound == id.dbName) {
        "the run state in $state belongs to $bound, not to ${id.dbName}; undo it on $bound"
    }
    val byPage = readSaves(file).groupBy { it.title }
    val report = UndoTally()
    for ([key, saves] in byPage) {
        if (save && !stopPolicy.mayContinue()) return report.toReport(stopped = true)
        val ref = refOf(key, saves.last()) ?: continue
        undoPage(ref, saves.sortedBy { it.revision.value }, save, merge, summary, report)
    }
    return report.toReport(stopped = false)
}

/** One edit `saves.jsonl` recorded. */
private class SavedEdit(
    val title: String,
    val namespace: Int?,
    val text: String?,
    val revision: RevisionId,
    val previous: RevisionId?,
)

private class UndoTally {
    val undone = mutableListOf<PageRef>()
    val pending = mutableListOf<PageRef>()
    val editedSince = mutableListOf<PageRef>()
    val created = mutableListOf<PageRef>()
    val gone = mutableListOf<PageRef>()
    val refused = mutableListOf<Pair<PageRef, String>>()

    fun toReport(stopped: Boolean) = UndoReport(undone, pending, editedSince, created, gone, refused, stopped)
}

private fun Wiki.refOf(key: String, save: SavedEdit): PageRef? {
    val namespace = save.namespace
    val text = save.text
    if (namespace != null && !text.isNullOrEmpty()) return ref(Title.Local(Namespace(namespace), text))
    return (parse(key) as? Title.Local)?.let { ref(it) }
}

private suspend fun Wiki.undoPage(
    ref: PageRef,
    saves: List<SavedEdit>,
    save: Boolean,
    merge: Boolean,
    summary: String,
    report: UndoTally,
) {
    val current = pages.freshContents(listOf(ref))[ref]
    when {
        saves.first().previous == null -> report.created += ref
        current == null -> report.gone += ref
        current.revisionId != saves.last().revision && !merge -> report.editedSince += ref
        !save -> report.pending += ref
        else -> {
            val refusal =
                saves.reversed().firstNotNullOfOrNull { edit ->
                    (pages.undo(ref, edit.revision, summary) as? EditOutcome.Refused)?.detail
                }
            if (refusal == null) report.undone += ref else report.refused += ref to refusal
        }
    }
}

private fun readSaves(file: Path): List<SavedEdit> =
    file
        .readText()
        .lines()
        .filter { it.isNotBlank() }
        .mapNotNull { line ->
            val json =
                try {
                    Json.parseToJsonElement(line) as? JsonObject
                } catch (e: SerializationException) {
                    throw IllegalStateException("$file has a line that is not a saved edit: $line", e)
                }
            json?.let(::savedEdit)
        }

private fun savedEdit(json: JsonObject): SavedEdit? {
    fun text(name: String) = (json[name] as? JsonPrimitive)?.contentOrNull
    fun number(name: String) = (json[name] as? JsonPrimitive)?.longOrNull
    val title = text("title") ?: return null
    val revision = number("revision") ?: return null
    return SavedEdit(
        title,
        number("namespace")?.toInt(),
        text("text"),
        RevisionId(revision),
        number("previous")?.let(::RevisionId),
    )
}

private const val SAVES_FILE = "saves.jsonl"

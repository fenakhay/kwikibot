package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.net.environmentVariable
import kotlin.math.roundToLong
import kotlinx.io.Sink
import kotlinx.io.writeString
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * Writes what a run did, as it happens.
 *
 * Two records matter after a run of thousands of pages: the diffs, to see what the bot changed or would
 * change, and the skips, to see what it left alone and why. Both are written as they happen and flushed, so a
 * run that is interrupted still leaves a usable record.
 *
 * Skips are JSON Lines because that is what survives being grepped, counted and fed back into the next run.
 *
 * Pages are named with their namespace: the wiki's own prefix when [namespaces] is given, the canonical
 * English one otherwise.
 *
 * @param diffs where unified diffs go, for edits computed in a dry run and edits saved; `null` to write none.
 * @param skips where skip records go, one JSON object per line; `null` to write none.
 * @param context how many unchanged lines to show either side of a change in a diff.
 * @param namespaces the wiki's namespaces, usually `wiki.namespaces`, for naming pages the way it does.
 */
public class RunLog(
    private val diffs: Sink? = null,
    private val skips: Sink? = null,
    private val context: Int = Diffs.DEFAULT_CONTEXT,
    private val namespaces: NamespaceMap? = null,
) {

    /**
     * Writes what [outcome] calls for: a diff for an edit, a record for a page left alone.
     *
     * A page not attempted or unchanged gets nothing. Neither is a decision about the page, and a stopped run
     * would otherwise log a line for every page it had in hand.
     */
    public fun record(outcome: PageOutcome) {
        val title = name(outcome.ref)
        when (outcome) {
            is PageOutcome.Pending -> writeDiff("diff", title, outcome.before, outcome.edit)
            is PageOutcome.Saved ->
                outcome.edit?.let { writeDiff("saved", title, outcome.before.orEmpty(), it) }
            is PageOutcome.Skipped -> writeSkip(title, "skipped", outcome.reason)
            is PageOutcome.Missing -> writeSkip(title, "missing", "page does not exist")
            is PageOutcome.Refused -> writeSkip(title, "refused", outcome.outcome.detail)
            is PageOutcome.Failed -> writeSkip(title, "failed", outcome.error.message.orEmpty())
            is PageOutcome.NotAttempted,
            is PageOutcome.Unchanged -> Unit
        }
    }

    private fun name(ref: PageRef): String =
        displayable(namespaces?.format(ref.title) ?: ref.title.toString())

    /**
     * Writes the diff [edit] makes to [before] under [label], if there are diffs to write. A section edit
     * carries only the section's new text, which cannot be diffed against the page, so it writes nothing.
     */
    private fun writeDiff(label: String, title: String, before: String, edit: Edit) {
        val sink = diffs ?: return
        if (edit.section != null) return
        val diff = Diffs.unified(before, edit.text, title, context)
        if (diff.isEmpty()) return

        sink.writeString("=== $label: $title ===\n")
        sink.writeString("$diff\n\n")
        sink.flush()
    }

    private fun writeSkip(title: String, kind: String, reason: String) {
        val sink = skips ?: return
        val record = buildJsonObject {
            put("title", JsonPrimitive(title))
            put("kind", JsonPrimitive(kind))
            put("reason", JsonPrimitive(reason))
        }

        sink.writeString("$record\n")
        sink.flush()
    }
}

/**
 * The terminal's width as the shell reports it in `COLUMNS`.
 *
 * @param otherwise the width to use when the shell reports none that makes sense.
 * @param variables reads an environment variable; the process's own environment unless a test says otherwise.
 */
internal fun terminalWidth(otherwise: Int, variables: (String) -> String? = ::environmentVariable): Int =
    variables("COLUMNS")?.toIntOrNull()?.takeIf { it > 0 } ?: otherwise

/** Reports each outcome to every one of [handlers], in order. */
public fun reportTo(vararg handlers: (PageOutcome) -> Unit): (PageOutcome) -> Unit = { outcome ->
    handlers.forEach { it(outcome) }
}

/** [value] to one decimal place, rounding a half up: `42.5`. */
internal fun tenths(value: Double): String {
    val scaled = (value * TENTHS_PER_UNIT).roundToLong()
    return "${scaled / TENTHS_PER_UNIT}.${scaled % TENTHS_PER_UNIT}"
}

/** [value] with its thousands set apart by commas: `3,120`. */
internal fun grouped(value: Int): String {
    val digits = value.toLong().let { if (it < 0) -it else it }.toString()
    val groups = digits.reversed().chunked(DIGITS_PER_GROUP).joinToString(",").reversed()
    return if (value < 0) "-$groups" else groups
}

/** [value] as at least two digits: `07`. */
internal fun twoDigits(value: Long): String = value.toString().padStart(2, '0')

private const val TENTHS_PER_UNIT = 10
private const val DIGITS_PER_GROUP = 3

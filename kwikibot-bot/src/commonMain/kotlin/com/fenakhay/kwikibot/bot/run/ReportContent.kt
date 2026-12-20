package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId

/** What became of a page, as a report groups it. */
internal enum class RowKind {
    SAVED,
    PENDING,
    SKIPPED,
    REFUSED,
    FAILED,
}

/**
 * One page's line in a report.
 *
 * @param order when it came, which breaks a tie between two lines for the same title.
 * @param title the page, named as the wiki names it.
 * @param kind what became of it.
 * @param text the edit summary of an edit, or why the page was left alone, refused or failed.
 * @param revision the revision a saved edit made.
 * @param changed whether it has a change a report could show.
 */
internal class Row(
    val order: Int,
    val title: String,
    val kind: RowKind,
    val text: String,
    val revision: RevisionId? = null,
    val changed: Boolean = false,
) {
    /** The revision a table of edits shows: the one the edit made, or [NO_REVISION] for an edit not saved. */
    val revisionText: String
        get() = if (revision == null) NO_REVISION else revision.toString()
}

/** What an edit changes, as a report shows it. */
internal sealed interface Change {

    /** A unified diff of the whole page. */
    class Diff(val text: String) : Change

    /** The new text of [section], which is all a section edit carries, and the [heading] of a new one. */
    class Section(val section: String, val text: String, val heading: String? = null) : Change {

        /** What the text is, for the line above it. */
        val label: String
            get() =
                when {
                    section != "new" -> "The new text of section $section:"
                    heading != null -> "A new section, $heading:"
                    else -> "A new section:"
                }
    }
}

/** A page whose change a report shows. */
internal class Shown(val row: Row, val change: Change)

/**
 * Everything a report renders, already in the order it is rendered in.
 *
 * @param heading the report's heading.
 * @param counts the run's counts.
 * @param edits the pages saved or to be saved.
 * @param shown the changes shown, at most as many as the report allows.
 * @param unshown the pages with a change past that limit.
 * @param skipped the pages left alone, or missing.
 * @param refused the pages the wiki refused.
 * @param failed the pages that failed.
 */
internal class ReportContent(
    val heading: String,
    val counts: BotReport,
    val edits: List<Row>,
    val shown: List<Shown>,
    val unshown: List<Row>,
    val skipped: List<Row>,
    val refused: List<Row>,
    val failed: List<Row>,
) {

    /** Whether no page has a line, so the report is its counts alone. */
    val isEmpty: Boolean
        get() = edits.isEmpty() && skipped.isEmpty() && refused.isEmpty() && failed.isEmpty()

    /** The counts as labels and values, leaving out the ones a run that did not stop or resume lacks. */
    val tally: List<Pair<String, String>>
        get() =
            listOf(
                    "Pages handled" to counts.processed,
                    "Saved" to counts.saved,
                    "Would change" to counts.pending,
                    "Skipped" to counts.skipped,
                    "Refused" to counts.refused,
                    "Failed" to counts.failed,
                )
                .plus(
                    listOf("Not attempted" to counts.notAttempted, "Resumed" to counts.resumed).filter {
                        [_, value] ->
                        value > 0
                    }
                )
                .map { [label, value] -> label to grouped(value) }

    /** Why the run stopped early, as a sentence, or `null` if it did not. */
    val stop: String?
        get() = counts.stopReason?.takeIf { counts.stopped }?.let { "The run stopped early: ${it.label}." }

    /** The headings and pages of the three lists of pages that were not edited, those with none left out. */
    val leftAlone: List<Pair<String, List<Row>>>
        get() =
            listOf(SKIPPED to skipped, REFUSED to refused, FAILED to failed).filter { it.second.isNotEmpty() }

    /** The words the three formats share, so they say the same thing. */
    companion object {
        const val EDITS = "Edits"
        const val CHANGES = "Changes"
        const val SKIPPED = "Skipped"
        const val REFUSED = "Refused"
        const val FAILED = "Failed"
        const val NOTHING = "No page was edited, skipped, refused or failed."
        const val PAGE = "Page"
        const val OUTCOME = "Outcome"
        const val SUMMARY = "Summary"
        const val REVISION = "Revision"

        /** What a row's outcome is called in the table of edits. */
        fun outcome(row: Row): String = if (row.kind == RowKind.SAVED) "saved" else "would change"

        /** The sentence above the pages whose change is not shown. */
        fun unshownLead(count: Int): String =
            "${grouped(count)} more ${if (count == 1) "page" else "pages"} changed, not shown here:"
    }
}

package com.fenakhay.kwikibot.bot.fix

import io.github.petertrr.diffutils.diff
import io.github.petertrr.diffutils.patch.ChangeDelta
import io.github.petertrr.diffutils.patch.Chunk
import io.github.petertrr.diffutils.patch.Delta

/** Renders what an edit would change, for review before anything is saved. */
public object Diffs {

    /** How many unchanged lines to show around each change. */
    public const val DEFAULT_CONTEXT: Int = 3

    /**
     * A unified diff of one page edit.
     *
     * Lines are split without their terminators and the diff supplies its own. Keeping the terminators makes
     * a page whose last line has no trailing newline render its `-` and the following `+` on one physical
     * line, which reads as content loss when the only change is an added newline at the end of the file.
     *
     * A diff's cost grows with the square of the lines that differ, so past [MAX_DIFFERING_LINES] of them
     * between the first change and the last the whole stretch is shown as one change: the old lines, then the
     * new, still with the context around it.
     */
    public fun unified(
        before: String,
        after: String,
        title: String,
        context: Int = DEFAULT_CONTEXT,
    ): String {
        val original = before.lines()
        val revised = after.lines()
        val deltas = bounded(original, revised) ?: diff(original, revised).deltas

        if (deltas.isEmpty()) return ""

        return buildList {
                add("--- old/$title")
                add("+++ new/$title")
                for (hunk in hunks(deltas, context)) addAll(hunk.render(original, context))
            }
            .joinToString("\n")
    }

    /**
     * The one change from the first line that differs to the last, when that stretch is too long to diff line
     * by line, or `null` when it is short enough.
     */
    private fun bounded(original: List<String>, revised: List<String>): List<Delta<String>>? {
        var start = 0
        while (start < original.size && start < revised.size && original[start] == revised[start]) start++
        var end = 0
        while (
            end < original.size - start &&
                end < revised.size - start &&
                original[original.size - 1 - end] == revised[revised.size - 1 - end]
        ) {
            end++
        }
        val old = original.subList(start, original.size - end)
        val new = revised.subList(start, revised.size - end)
        if (old.size + new.size <= MAX_DIFFERING_LINES) return null
        return listOf(ChangeDelta(Chunk(start, old), Chunk(start, new)))
    }

    /** The most lines that differ, old and new together, that are diffed line by line. */
    private const val MAX_DIFFERING_LINES = 4_000

    /**
     * The changes grouped into hunks: one starts where the context after the change before it would no longer
     * reach the context before it, and context that only touches still joins them.
     */
    private fun hunks(deltas: List<Delta<String>>, context: Int): List<List<Delta<String>>> =
        deltas.fold(mutableListOf<MutableList<Delta<String>>>()) { hunks, delta ->
            val last = hunks.lastOrNull()?.last()
            if (
                last != null &&
                    last.source.position + last.source.size() + context >= delta.source.position - context
            ) {
                hunks.last() += delta
            } else {
                hunks += mutableListOf(delta)
            }
            hunks
        }

    /**
     * One hunk: its header, then the unchanged lines and the changes in the order of the original, at most
     * [context] unchanged lines either side.
     */
    private fun List<Delta<String>>.render(original: List<String>, context: Int): List<String> {
        val body = mutableListOf<String>()
        var removed = 0
        var added = 0

        fun unchanged(from: Int, until: Int) {
            for (line in from until until) body += " ${original[line]}"
            removed += until - from
            added += until - from
        }

        val first = first()
        unchanged(maxOf(0, first.source.position - context), first.source.position)
        for ([index, delta] in withIndex()) {
            if (index > 0) {
                val previous = this[index - 1]
                unchanged(previous.source.position + previous.source.size(), delta.source.position)
            }
            delta.source.lines.forEach { body += "-$it" }
            delta.target.lines.forEach { body += "+$it" }
            removed += delta.source.size()
            added += delta.target.size()
        }
        val last = last()
        val after = last.source.position + last.source.size()
        unchanged(after, minOf(original.size, after + context))

        val from = maxOf(1, first.source.position + 1 - context)
        val to = maxOf(1, first.target.position + 1 - context)
        return listOf("@@ -$from,$removed +$to,$added @@") + body
    }
}

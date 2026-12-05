package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.run.undoRun
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.net.displayable
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import kotlinx.io.files.Path

/**
 * Undoes the edits a run recorded saving into its `--state` directory: a dry run, saying what it would undo,
 * unless given `--save`.
 */
internal class UndoRun(environment: CliEnvironment) : WikiCommand("undo-run", environment) {
    override fun help(context: Context): String = "Undo the edits a run saved, from its --state directory."

    private val state: Path by
        option("--state", help = "The run's state directory.").convert { Path(it) }.required()

    private val save: Boolean by
        option("--save", help = "Undo the edits; without it, only say what would be.").flag()

    private val merge: Boolean by
        option("--merge", help = "Try undoing pages edited since, which the wiki merges or refuses.").flag()

    private val summary: String by
        option("--summary", help = "The summary of each undo.").default("Undoing an earlier bot run")

    override suspend fun run(wiki: Wiki) {
        if (save && wiki.identity.isAnonymous) refuse("log in to undo a run: the wiki sees an anonymous user")
        val report =
            try {
                wiki.undoRun(state, save = save, merge = merge, summary = summary)
            } catch (e: IllegalArgumentException) {
                refuse(e.message.orEmpty(), e)
            }
        list(wiki, if (save) "undone" else "would undo, given --save", report.undone + report.pending)
        list(wiki, "edited since, left alone (--merge tries them)", report.editedSince)
        list(wiki, "created by the run, left for deleting by hand", report.created)
        list(wiki, "no longer there", report.gone)
        list(wiki, "refused", report.refused.map { it.first })
        report.refused.forEach { [ref, why] ->
            echo(displayable("  ${wiki.namespaces.format(ref.title)}: $why"))
        }
        if (report.stopped) echo("stopped before every page was done")
        if (!report.clean) throw ProgramResult(1)
    }

    private fun list(wiki: Wiki, heading: String, refs: List<PageRef>) {
        if (refs.isEmpty()) return
        echo("${refs.size} $heading:")
        refs.forEach { echo(displayable("  ${wiki.namespaces.format(it.title)}")) }
    }
}

/** Stops the command with [message], made safe to show, and [cause] kept for whoever reads the trace. */
internal fun refuse(message: String, cause: Exception? = null): Nothing =
    throw CliktError(displayable(message), cause)

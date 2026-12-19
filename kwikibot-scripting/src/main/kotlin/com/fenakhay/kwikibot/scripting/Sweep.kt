package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.run.BotReport
import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.bot.run.Progress
import com.fenakhay.kwikibot.bot.run.RunLog
import com.fenakhay.kwikibot.bot.run.botRun
import com.fenakhay.kwikibot.bot.run.reportTo
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.bot.source.count
import com.fenakhay.kwikibot.model.WikiError
import io.github.oshai.kotlinlogging.KotlinLogging

/**
 * Runs [block] over [pages] as a bot run with everything the command line and `kwikibot.toml` set, prints its
 * report, and gives the status to exit with.
 *
 * The run honours `--save`, `--limit`, the stop page and the other common flags, and `{{nobots}}` as this
 * account, as `wiki.botRun` does with `options.applyTo` and `config.applyTo`. It writes the diffs to the file
 * `--diff-log` names and the pages left alone to the one `--skip-log` names, beside whatever `onOutcome`
 * [block] sets.
 *
 * Unless `--no-progress` says not to, it shows its progress: drawn by Mordant when standard output is a
 * terminal, as [terminalProgress] draws it, or as a plain line on standard error when only that is one. A
 * source that knows its size, as a category or a file of titles does, gives it a total from the start. A dry
 * run over a dump, `dump:pages.xml.bz2`, works on the dump's text and reads nothing from the wiki.
 *
 * ```
 * bot {
 *     sweep(PageSourceSpec.parse("cat:Typos")) {
 *         transform { page -> Edit(page.text.replace("teh", "the"), "Fixing a typo") }
 *     }
 * }
 * ```
 *
 * @param pages the pages to work through.
 * @param block the rest of the run: its transform, and anything else it sets.
 */
public suspend fun BotStart.sweep(pages: PageSource, block: BotRunBuilder.() -> Unit): Int {
    val expected = if (options.progress) countOf(pages) else null
    val display = if (options.progress) terminalProgress() else null
    val logs = if (options.diffLog != null || options.skipLog != null) options.runLog(wiki) else null
    val report =
        wiki.botRun(options.stopPolicy(wiki)) {
            options.applyTo(this, wiki)
            config.applyTo(this)
            source(pages, wiki)
            expectedPages = expected
            display?.let { progress = Progress(total = null, display = it) }
            block()
            logs?.let { recordIn(it) }
        }
    println(report)
    return report.exitStatus()
}

private val log = KotlinLogging.logger {}

/** Has the run record each outcome in [logs] too, after whatever already hears its outcomes. */
private fun BotRunBuilder.recordIn(logs: RunLog) {
    val asked = onOutcome
    onOutcome = if (asked == null) logs::record else reportTo(asked, logs::record)
}

/** How many pages [pages] will give, or `null` when it cannot tell, or asking the wiki fails. */
private suspend fun BotStart.countOf(pages: PageSource): Int? =
    try {
        pages.count(wiki)
    } catch (e: WikiError) {
        log.warn { "counting the pages to work through failed, so the run shows no total: ${e.message}" }
        null
    }

/** The status a script exits with after this run: 0, or 1 when a page failed or was refused or it stopped. */
public fun BotReport.exitStatus(): Int = if (failed == 0 && refused == 0 && !stopped) 0 else 1

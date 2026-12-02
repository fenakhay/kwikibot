package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.run.BotReport
import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.bot.run.botRun
import com.fenakhay.kwikibot.bot.source.PageSource

/**
 * Runs [block] over [pages] as a bot run with everything the command line and `kwikibot.toml` set, prints its
 * report, and gives the status to exit with.
 *
 * The run honours `--save`, `--limit`, the stop page and the other common flags, and `{{nobots}}` as this
 * account, as `wiki.botRun` does with `options.applyTo` and `config.applyTo`.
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
    val report =
        wiki.botRun(options.stopPolicy(wiki)) {
            options.applyTo(this, wiki)
            config.applyTo(this)
            source(pages.pages(wiki))
            block()
        }
    println(report)
    return report.exitStatus()
}

/** The status a script exits with after this run: 0, or 1 when a page failed or was refused or it stopped. */
public fun BotReport.exitStatus(): Int = if (failed == 0 && refused == 0 && !stopped) 0 else 1

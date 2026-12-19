package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.botMain
import com.fenakhay.kwikibot.net.displayable
import kotlin.script.experimental.annotations.KotlinScript

/**
 * A bot written as a script, `*.bot.kts`, run with `kwikibot run`.
 *
 * Everything a bot usually needs is already imported: the run builder, page sources, fixes, the wikitext API,
 * the client and the model, and `kotlinx.coroutines.flow`. More can come from Maven with `@file:DependsOn`,
 * and from another repository named with `@file:Repository`.
 *
 * ```
 * bot {
 *     val report =
 *         wiki.botRun(options.stopPolicy(wiki)) {
 *             options.applyTo(this, wiki)
 *             source(flowOf(wiki.ref("Sandbox")))
 *             transform { page -> Edit(page.text + "\nHello.", "Saying hello") }
 *         }
 *     println(report)
 *     0
 * }
 * ```
 *
 * @param args what followed the script on the command line: the common bot flags and the script's own.
 */
@KotlinScript(
    displayName = "kwikibot bot",
    fileExtension = "bot.kts",
    compilationConfiguration = BotScriptCompilation::class,
    evaluationConfiguration = BotScriptEvaluation::class,
)
public abstract class BotScript(public val args: Array<String>) {

    /**
     * Starts the bot as `botMain` does: reads the common flags and `kwikibot.toml`, logs in, checks the
     * account, runs [block] with the wiki, and exits with the status it returns.
     *
     * A [ScriptUsage] the block throws, from [ScriptArguments], is printed with the script's usage and exits
     * with 2. Its control characters are escaped, since what it names can come from a configuration file.
     *
     * @param anonymous whether the bot may run without logging in, as long as it does not save.
     * @param block the bot, given the wiki, the options and the arguments left over, returning the status to
     *   exit with.
     */
    public fun bot(anonymous: Boolean = false, block: suspend BotStart.() -> Int): Unit =
        botMain(args, anonymous) {
            try {
                block()
            } catch (e: ScriptUsage) {
                System.err.println(
                    displayable("${e.message}\nusage: kwikibot run ${e.usage}", multiline = true)
                )
                USAGE_STATUS
            }
        }
}

private const val USAGE_STATUS = 2

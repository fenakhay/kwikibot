package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.botMain
import com.fenakhay.kwikibot.net.Kwikibot
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.net.transport.TransportListener
import java.io.BufferedReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * `kwikibot shell`: Kotlin, a line at a time, against a logged-in wiki.
 *
 * It starts as a bot does, reading the common flags and `kwikibot.toml` and logging in, or without logging in
 * when given `--anonymous`. Every line runs against a [ShellContext], with what a bot script imports already
 * imported. Nothing that would change the wiki is sent unless the shell was started with `--save`, and then
 * only once it has been shown and agreed to.
 */
public object BotShell {

    /** Runs the shell with the common flags and `--anonymous` in [args], and exits when it ends. */
    @JvmStatic
    public fun main(args: Array<String>) {
        val anonymous = ANONYMOUS in args
        val input = System.`in`.bufferedReader()
        val guard = WriteGuard { question -> confirm(question, input) }
        val flags = args.filter { it != ANONYMOUS }.toTypedArray()
        botMain(flags, anonymous, { it.copy(listener = TransportListener.of(it.listener, guard)) }) {
            if (arguments.isNotEmpty()) {
                val extra = arguments.joinToString(" ")
                System.err.println(
                    displayable("kwikibot shell takes nothing but the common flags, not $extra")
                )
                return@botMain USAGE
            }
            guard.saving = options.save
            val context = ShellContext(wiki, options, config)
            val mode = if (options.save) "asking before each change" else "read-only"
            val where = "${wiki.info.server} as ${wiki.identity.name}"
            print(displayable("kwikibot ${Kwikibot.version} shell on $where, $mode") + "\n")
            print("wiki, options and config are ready; :help lists the commands, :quit or Ctrl-D leaves\n")
            withContext(Dispatchers.IO) {
                ReplEngine(context, IMPORTS).use { engine ->
                    Shell(engine::eval, input::readLine, ::print).run()
                }
            }
            0
        }
    }

    private fun confirm(question: String, input: BufferedReader): Boolean {
        print("$question\nSend it? (y = send, n = cancel) ")
        return input.readLine()?.trim()?.lowercase() in setOf("y", "yes")
    }

    private const val ANONYMOUS = "--anonymous"
    private const val USAGE = 2
}

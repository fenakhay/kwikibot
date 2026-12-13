@file:JvmName("BotMain")

package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.client.WikiConfig
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

/** Runs the bot on this thread, then exits the process with its status. */
public actual fun botMain(args: Array<String>, anonymous: Boolean, block: suspend BotStart.() -> Int) {
    botMain(args, anonymous, { it }, block)
}

/** Runs the bot on this thread with the client's settings as [wikiConfig] makes them, then exits. */
public actual fun botMain(
    args: Array<String>,
    anonymous: Boolean,
    wikiConfig: (WikiConfig) -> WikiConfig,
    block: suspend BotStart.() -> Int,
) {
    quietLoggingStart()
    exitProcess(
        runBlocking { exitStatus(args.toList(), anonymous, BotEnvironment.SYSTEM, wikiConfig, block) }
    )
}

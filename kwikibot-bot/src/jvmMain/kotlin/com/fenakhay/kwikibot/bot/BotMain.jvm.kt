@file:JvmName("BotMain")

package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.environmentVariable
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

/** Runs the bot on this thread, then exits the process with its status. */
@NotCoverable("the entry point of a program, which ends the process")
public actual fun botMain(args: Array<String>, anonymous: Boolean, block: suspend BotStart.() -> Int) {
    botMain(args, anonymous, { it }, block)
}

/** Runs the bot on this thread with the client's settings as [wikiConfig] makes them, then exits. */
@NotCoverable("the entry point of a program, which ends the process")
public actual fun botMain(
    args: Array<String>,
    anonymous: Boolean,
    wikiConfig: (WikiConfig) -> WikiConfig,
    block: suspend BotStart.() -> Int,
) {
    quietLoggingStart(::environmentVariable)
    exitProcess(runBlocking { exitStatus(args.toList(), anonymous, systemEnvironment(), wikiConfig, block) })
}

package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.client.WikiConfig
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Starts the bot and returns; Node exits with its status once it is done. */
public actual fun botMain(args: Array<String>, anonymous: Boolean, block: suspend BotStart.() -> Int) {
    botMain(args, anonymous, { it }, block)
}

/** Starts the bot with the client's settings as [wikiConfig] makes them, and returns. */
public actual fun botMain(
    args: Array<String>,
    anonymous: Boolean,
    wikiConfig: (WikiConfig) -> WikiConfig,
    block: suspend BotStart.() -> Int,
) {
    quietLoggingStart()
    MainScope().launch {
        val status = exitStatus(args.toList(), anonymous, BotEnvironment.SYSTEM, wikiConfig, block)
        val process: dynamic = js("typeof process === 'undefined' ? null : process")
        if (process != null) process.exit(status)
    }
}

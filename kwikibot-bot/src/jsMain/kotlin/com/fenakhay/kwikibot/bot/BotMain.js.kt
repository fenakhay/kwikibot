package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.environmentVariable
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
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
    launchBot(args, anonymous, wikiConfig, null, block)
}

/** Starts the bot, logged in with what [credentials] gives, and returns. */
public actual fun botMain(
    args: Array<String>,
    credentials: (ApiEndpoint) -> Credentials?,
    anonymous: Boolean,
    wikiConfig: (WikiConfig) -> WikiConfig,
    block: suspend BotStart.() -> Int,
) {
    launchBot(args, anonymous, wikiConfig, credentials, block)
}

private fun launchBot(
    args: Array<String>,
    anonymous: Boolean,
    wikiConfig: (WikiConfig) -> WikiConfig,
    login: ((ApiEndpoint) -> Credentials?)?,
    block: suspend BotStart.() -> Int,
) {
    quietLoggingStart(::environmentVariable)
    MainScope().launch {
        val status = exitStatus(args.toList(), anonymous, systemEnvironment(), wikiConfig, login, block)
        val process: dynamic = js("typeof process === 'undefined' ? null : process")
        if (process != null) process.exit(status)
    }
}

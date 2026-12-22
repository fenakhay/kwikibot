package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.transport.ApiEndpoint

/**
 * [botMain], logging in with what [credentials] gives for the wiki `kwikibot.toml` names, not with the file's
 * login or the environment: for a host that keeps its bots' passwords and tokens itself.
 *
 * [credentials] answers [Credentials.Anonymous] to open the wiki without logging in, which [anonymous] has to
 * allow and `--save` never does, and `null` to refuse to log in to that wiki at all, which stops the bot
 * before anything is sent there. The file still names the wiki and the client's settings.
 *
 * @param args the command line, common flags and the bot's own.
 * @param credentials the login to use on the wiki at an endpoint, or `null` to refuse it.
 * @param anonymous whether the bot may run without logging in, as for [botMain].
 * @param wikiConfig the settings to make the client with, from those the flags and `kwikibot.toml` make.
 * @param block the bot, returning its exit status.
 */
public expect fun botMain(
    args: Array<String>,
    credentials: (ApiEndpoint) -> Credentials?,
    anonymous: Boolean = false,
    wikiConfig: (WikiConfig) -> WikiConfig = { it },
    block: suspend BotStart.() -> Int,
)

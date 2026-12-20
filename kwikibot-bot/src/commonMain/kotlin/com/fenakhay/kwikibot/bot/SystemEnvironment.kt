package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.environmentVariable

/**
 * The machine [botMain] runs on: its configuration files, its environment, its standard error, and a client
 * that logs in to the wiki.
 */
internal fun systemEnvironment(): BotEnvironment =
    BotEnvironment(
        findConfig = ::foundConfig,
        variables = ::environmentVariable,
        errors = standardError(),
        open = ::openWiki,
    )

/** The configuration [BotConfig.find] finds on this machine. */
@NotCoverable("reads the configuration files of the machine it runs on")
private fun foundConfig(): BotConfig? = BotConfig.find()

/**
 * The wiki [config] names, logged in to with [credentials] on a client made from [wikiConfig], given to
 * [use].
 */
@NotCoverable("logs in to a real wiki, which no test does")
private suspend fun openWiki(
    config: BotConfig,
    wikiConfig: WikiConfig,
    credentials: Credentials,
    use: suspend (Wiki) -> Int,
): Int = WikiClient(wikiConfig, credentials).use { use(config.connect(it)) }

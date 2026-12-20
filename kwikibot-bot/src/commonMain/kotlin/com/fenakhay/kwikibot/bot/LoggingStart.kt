package com.fenakhay.kwikibot.bot

import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration

/**
 * Turns off the line kotlin-logging prints when it starts, unless `KOTLIN_LOGGING_STARTUP_MESSAGE`, read from
 * [variables], says what to do. It takes effect only if nothing has logged yet, as in a bot that logs nothing
 * before calling [botMain].
 */
internal fun quietLoggingStart(variables: (String) -> String?) {
    if (variables("KOTLIN_LOGGING_STARTUP_MESSAGE") == null)
        KotlinLoggingConfiguration.logStartupMessage = false
}

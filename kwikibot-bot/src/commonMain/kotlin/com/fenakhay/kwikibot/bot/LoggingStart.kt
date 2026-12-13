package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.net.environmentVariable
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration

/**
 * Turns off the line kotlin-logging prints when it starts, unless [variable],
 * `KOTLIN_LOGGING_STARTUP_MESSAGE`, says what to do. It takes effect only if nothing has logged yet, as in a
 * bot that logs nothing before calling [botMain].
 */
internal fun quietLoggingStart(variable: String? = environmentVariable("KOTLIN_LOGGING_STARTUP_MESSAGE")) {
    if (variable == null) KotlinLoggingConfiguration.logStartupMessage = false
}

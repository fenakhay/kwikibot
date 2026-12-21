package com.fenakhay.kwikibot.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant

/** Read with kotlinx-datetime, from the operating system's zone database. */
internal actual fun wallClock(zone: String): (LocalDateTime) -> Instant {
    val timeZone = TimeZoneContext.System.get(zone)
    return { it.toInstant(timeZone, TransitionHandler.USE_OFFSET_BEFORE) }
}

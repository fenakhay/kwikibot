package com.fenakhay.kwikibot.bot.run

import io.github.oshai.kotlinlogging.Appender
import io.github.oshai.kotlinlogging.DirectLoggerFactory
import io.github.oshai.kotlinlogging.KLoggingEvent
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** What kotlin-logging's direct appender logs while a progress display is drawn goes above it. */
class LoggingGuardTest {

    private class Recorder : Appender {
        val messages = mutableListOf<String?>()

        override fun log(loggingEvent: KLoggingEvent) {
            messages += loggingEvent.message
        }
    }

    private fun withDirectLogging(block: (Recorder) -> Unit) {
        val factory = KotlinLoggingConfiguration.loggerFactory
        KotlinLoggingConfiguration.loggerFactory = DirectLoggerFactory
        val appender = KotlinLoggingConfiguration.direct.appender
        val recorder = Recorder()
        KotlinLoggingConfiguration.direct.appender = recorder
        try {
            block(recorder)
        } finally {
            KotlinLoggingConfiguration.direct.appender = appender
            KotlinLoggingConfiguration.loggerFactory = factory
        }
    }

    @Test
    fun `a log event is written above the display and the appender is put back after`() =
        withDirectLogging { recorder ->
            val calls = mutableListOf<String>()
            val undo = guardLogging { write ->
                calls += "clear"
                write()
                calls += "draw"
            }
            val again = guardLogging { it() }

            KotlinLogging.logger("progress-test").warn { "a warning" }
            again()
            undo()

            calls shouldBe listOf("clear", "draw")
            recorder.messages shouldBe listOf("a warning")
            (KotlinLoggingConfiguration.direct.appender === recorder) shouldBe true
        }

    @Test
    fun `an appender set while the display was drawn is left in place when it ends`() =
        withDirectLogging { recorder ->
            val undo = guardLogging { it() }
            val other = Recorder()
            KotlinLoggingConfiguration.direct.appender = other

            undo()

            (KotlinLoggingConfiguration.direct.appender === other) shouldBe true
            recorder.messages shouldBe emptyList()
        }
}

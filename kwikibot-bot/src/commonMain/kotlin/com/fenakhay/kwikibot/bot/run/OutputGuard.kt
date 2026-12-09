package com.fenakhay.kwikibot.bot.run

import io.github.oshai.kotlinlogging.Appender
import io.github.oshai.kotlinlogging.DirectLoggerFactory
import io.github.oshai.kotlinlogging.KLoggingEvent
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration

/**
 * Has kotlin-logging's direct appender write through [above] while a progress display is drawn, and returns
 * what puts it back. Does nothing where logging goes through another factory, as slf4j's on the JVM, which
 * writes where [guardOutput]'s platform part catches it.
 */
internal fun guardLogging(above: (() -> Unit) -> Unit): () -> Unit {
    if (KotlinLoggingConfiguration.loggerFactory != DirectLoggerFactory) return {}
    val inner = KotlinLoggingConfiguration.direct.appender
    if (inner is AboveProgress) return {}
    val guarded = AboveProgress(inner, above)
    KotlinLoggingConfiguration.direct.appender = guarded
    return {
        if (KotlinLoggingConfiguration.direct.appender === guarded)
            KotlinLoggingConfiguration.direct.appender = inner
    }
}

/** An appender that has [inner] write its event above the progress display. */
private class AboveProgress(private val inner: Appender, private val above: (() -> Unit) -> Unit) : Appender {
    override fun log(loggingEvent: KLoggingEvent) {
        above { inner.log(loggingEvent) }
    }
}

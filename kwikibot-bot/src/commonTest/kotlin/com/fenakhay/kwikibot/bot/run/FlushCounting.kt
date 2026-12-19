package com.fenakhay.kwikibot.bot.run

import kotlinx.io.Buffer
import kotlinx.io.RawSink

/** A sink that keeps what was written and counts how often it was flushed. */
class FlushCounting : RawSink {
    private val written = Buffer()

    var flushes = 0
        private set

    override fun write(source: Buffer, byteCount: Long) {
        written.write(source, byteCount)
    }

    override fun flush() {
        flushes++
    }

    override fun close() = Unit

    fun text(): String = written.text()
}

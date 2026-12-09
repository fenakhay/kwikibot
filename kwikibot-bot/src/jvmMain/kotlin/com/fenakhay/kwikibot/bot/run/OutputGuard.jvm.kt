package com.fenakhay.kwikibot.bot.run

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.PrintStream

/**
 * Replaces `System.err` with a stream that holds what is written until a line ends and then writes the line
 * through [above], which is where slf4j-simple and most of what a bot prints to standard error go. Puts the
 * stream back, with any part line it held, when the display ends, unless something else replaced it since.
 */
internal actual fun guardOutput(above: (() -> Unit) -> Unit): () -> Unit {
    val logging = guardLogging(above)
    val original = System.err
    val lines = LineGuard(original, above)
    val guarded = PrintStream(lines, true)
    System.setErr(guarded)
    return {
        logging()
        lines.release()
        if (System.err === guarded) System.setErr(original)
    }
}

/** Writes whole lines to [original] through [above], holding a part line until it ends. */
private class LineGuard(private val original: PrintStream, private val above: (() -> Unit) -> Unit) :
    OutputStream() {
    private val pending = ByteArrayOutputStream()

    @Synchronized
    override fun write(b: Int) {
        pending.write(b)
        if (b == NEWLINE) writeHeld()
    }

    @Synchronized
    override fun write(b: ByteArray, off: Int, len: Int) {
        pending.write(b, off, len)
        if ((off until off + len).any { b[it].toInt() == NEWLINE }) writeHeld()
    }

    /** Writes what is held as it is, without the display, once the display has ended. */
    @Synchronized
    fun release() {
        if (pending.size() > 0) {
            original.write(pending.toByteArray())
            original.flush()
            pending.reset()
        }
    }

    private fun writeHeld() {
        val bytes = pending.toByteArray()
        pending.reset()
        above {
            original.write(bytes)
            original.flush()
        }
    }

    private companion object {
        const val NEWLINE = '\n'.code
    }
}

import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.bot.run.Progress as ClientProgress
import com.fenakhay.kwikibot.bot.run.ProgressDisplay
import com.fenakhay.kwikibot.bot.run.RunLog as ClientRunLog
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit
import kotlinx.io.Buffer
import kotlinx.io.RawSink
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

/** Makes a log writing where [options] says, and nowhere unless it says. */
@JsExport
public fun createRunLog(options: RunLogOptions? = null): RunLog =
    RunLog(
        ClientRunLog(
            sinkOf(options?.onDiff, options?.diffFile),
            sinkOf(options?.onSkip, options?.skipFile),
            options?.context ?: Diffs.DEFAULT_CONTEXT,
            options?.namespaces?.namespaces,
        )
    )

/** Makes a progress display as [options] says. */
@JsExport
public fun createProgress(options: ProgressOptions? = null): Progress {
    val clock = options?.now
    val write = options?.write ?: ::standardError
    val width = options?.width ?: ProgressDisplay.FOLLOW_TERMINAL
    val sink = TextSink(write).buffered()
    val enabled = options?.enabled ?: (options?.write != null || standardErrorIsTerminal())
    val progress =
        if (clock == null) ClientProgress(options?.total, sink, enabled, width)
        else ClientProgress(options.total, sink, enabled, width, ClockedSource(clock))
    progress.maxEdits = options?.maxEdits
    return Progress(progress)
}

/** Whether Node's standard error is a terminal; never in a browser. */
private fun standardErrorIsTerminal(): Boolean =
    js("typeof process !== 'undefined' && process.stderr != null && process.stderr.isTTY === true") as Boolean

private class ClockedSource(private val now: () -> Double) :
    AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
    override fun read(): Long = now().toLong()
}

private fun sinkOf(write: ((String) -> Unit)?, file: String?): Sink? =
    when {
        write != null -> TextSink(write).buffered()
        file != null -> {
            requireFileSystem("a log file")
            val path = Path(file)
            path.parent?.let { SystemFileSystem.createDirectories(it) }
            SystemFileSystem.sink(path, append = true).buffered()
        }
        else -> null
    }

/** Hands what is written to it to [write], as text. */
/**
 * Text written a piece at a time, handed to [write] only in whole characters: a character whose UTF-8 bytes
 * fall across two pieces waits for the rest rather than coming out as a replacement character.
 */
private class TextSink(private val write: (String) -> Unit) : RawSink {
    private val pending = Buffer()

    override fun write(source: Buffer, byteCount: Long) {
        pending.write(source, byteCount)
        val whole = wholeCharacters()
        if (whole > 0) write(pending.readString(whole))
    }

    /** How many of the pending bytes end on a character boundary. */
    private fun wholeCharacters(): Long {
        val size = pending.size
        var start = size - 1
        while (
            start >= 0 &&
                size - start <= MAX_UTF8 &&
                pending[start].toInt() and CONTINUATION_MASK == CONTINUATION
        ) {
            start--
        }
        if (start < 0) return size
        val lead = pending[start].toInt() and BYTE
        val length =
            when {
                lead < 0x80 -> 1
                lead and 0xE0 == 0xC0 -> 2
                lead and 0xF0 == 0xE0 -> 3
                lead and 0xF8 == 0xF0 -> 4
                else -> 1
            }
        return if (size - start >= length) size else start
    }

    override fun flush() = Unit

    override fun close() {
        if (pending.size > 0) write(pending.readString())
    }
}

private const val MAX_UTF8 = 4

private const val CONTINUATION_MASK = 0xC0

private const val CONTINUATION = 0x80

private const val BYTE = 0xFF

private fun standardError(text: String) {
    val process: dynamic = js("typeof process === 'undefined' ? null : process")
    if (process != null) process.stderr.write(text) else console.error(text)
}

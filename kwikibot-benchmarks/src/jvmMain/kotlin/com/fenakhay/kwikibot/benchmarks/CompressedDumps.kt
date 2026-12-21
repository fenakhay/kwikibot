package com.fenakhay.kwikibot.benchmarks

import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.io.files.Path
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream

internal actual fun compressedDump(name: String): Path {
    val plain = File(DumpFiles.written(DumpFiles.PLAIN, revisions = 1).toString())
    return when (name) {
        DumpFiles.GZIP -> compressed(plain, name) { GZIPOutputStream(it) }
        DumpFiles.BZIP2 -> compressed(plain, name) { BZip2CompressorOutputStream(it) }
        else -> error("no dump is named $name")
    }
}

/** [plain] compressed by [wrap] into the file [name] beside the corpus, written once. */
internal fun compressed(plain: File, name: String, wrap: (OutputStream) -> OutputStream): Path {
    val file = File(CORPUS_DIRECTORY, name)
    if (!file.exists()) {
        val partial = File(CORPUS_DIRECTORY, "$name.${System.nanoTime()}.partial")
        wrap(BufferedOutputStream(partial.outputStream())).use { out ->
            plain.inputStream().use { it.copyTo(out) }
        }
        check(partial.renameTo(file)) { "failed to write $file" }
    }
    return Path(file.path)
}

/** Writes every dump the dump benchmarks read, so that platforms without compressors find them written. */
fun main() {
    DumpFiles.written(DumpFiles.HISTORY, revisions = DumpFiles.REVISIONS)
    DumpFiles.full()
    compressedDump(DumpFiles.GZIP)
    compressedDump(DumpFiles.BZIP2)
}

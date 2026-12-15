package com.fenakhay.kwikibot.benchmarks

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal actual fun compressedDump(name: String): Path {
    val path = Path(CORPUS_DIRECTORY, name)
    check(SystemFileSystem.exists(path)) { "$name missing: run :kwikibot-benchmarks:writeDumps" }
    return path
}

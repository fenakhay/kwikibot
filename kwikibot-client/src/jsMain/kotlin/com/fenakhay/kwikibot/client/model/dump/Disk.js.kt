package com.fenakhay.kwikibot.client.model.dump

import kotlinx.io.IOException
import kotlinx.io.files.Path

internal actual fun createNew(path: Path): Boolean {
    val fs = nodeModule("fs") ?: throw UnsupportedOperationException("files can only be locked on Node")
    val failure =
        runCatching { fs.closeSync(fs.openSync(path.toString(), "wx")) }.exceptionOrNull() ?: return true
    if (failure.asDynamic().code == "EEXIST") return false
    throw IOException("cannot create $path", failure)
}

internal actual fun freeBytes(path: Path): Long? {
    val fs = nodeModule("fs") ?: return null
    val directory = existingAncestor(path) ?: return null
    if (fs.statfsSync == undefined) return null
    val stat = fs.statfsSync(directory.toString())
    return (stat.bavail.unsafeCast<Double>() * stat.bsize.unsafeCast<Double>()).toLong()
}

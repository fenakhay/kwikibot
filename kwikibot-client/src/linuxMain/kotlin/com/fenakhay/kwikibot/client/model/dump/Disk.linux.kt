package com.fenakhay.kwikibot.client.model.dump

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.io.IOException
import kotlinx.io.files.Path
import platform.linux.statvfs
import platform.posix.EEXIST
import platform.posix.O_CREAT
import platform.posix.O_EXCL
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.open

@OptIn(ExperimentalForeignApi::class)
internal actual fun createNew(path: Path): Boolean {
    val descriptor = open(path.toString(), O_CREAT or O_EXCL or O_WRONLY, OWNER_READ_WRITE)
    if (descriptor >= 0) {
        close(descriptor)
        return true
    }
    if (errno == EEXIST) return false
    throw IOException("cannot create $path: error $errno")
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun freeBytes(path: Path): Long? {
    val directory = existingAncestor(path) ?: return null
    return memScoped {
        val stat = alloc<statvfs>()
        if (statvfs(directory.toString(), stat.ptr) != 0) null
        else stat.f_bavail.convert<Long>() * stat.f_frsize.convert<Long>()
    }
}

/** `0600`: only the owner may read or write the file. */
private const val OWNER_READ_WRITE = 384

package com.fenakhay.kwikibot.client.model.dump

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.io.IOException
import kotlinx.io.files.Path
import platform.windows.CREATE_NEW
import platform.windows.CloseHandle
import platform.windows.CreateFileW
import platform.windows.ERROR_FILE_EXISTS
import platform.windows.FILE_ATTRIBUTE_NORMAL
import platform.windows.GENERIC_WRITE
import platform.windows.GetDiskFreeSpaceExW
import platform.windows.GetLastError
import platform.windows.INVALID_HANDLE_VALUE
import platform.windows.ULARGE_INTEGER

@OptIn(ExperimentalForeignApi::class)
internal actual fun createNew(path: Path): Boolean {
    val handle =
        CreateFileW(
            path.toString(),
            GENERIC_WRITE.toUInt(),
            0u,
            null,
            CREATE_NEW.toUInt(),
            FILE_ATTRIBUTE_NORMAL.toUInt(),
            null,
        )
    if (handle != INVALID_HANDLE_VALUE) {
        CloseHandle(handle)
        return true
    }
    val error = GetLastError()
    if (error == ERROR_FILE_EXISTS.toUInt()) return false
    throw IOException("cannot create $path: error $error")
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun freeBytes(path: Path): Long? {
    val directory = existingAncestor(path) ?: return null
    return memScoped {
        val free = alloc<ULARGE_INTEGER>()
        if (GetDiskFreeSpaceExW(directory.toString(), free.ptr, null, null) == 0) null
        else free.QuadPart.toLong()
    }
}

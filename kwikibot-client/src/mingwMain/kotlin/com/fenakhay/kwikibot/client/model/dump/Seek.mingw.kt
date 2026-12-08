package com.fenakhay.kwikibot.client.model.dump

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.FILE
import platform.posix.SEEK_SET
import platform.posix._fseeki64

@OptIn(ExperimentalForeignApi::class)
internal actual fun seekTo(file: CPointer<FILE>, position: Long): Boolean =
    _fseeki64(file, position, SEEK_SET) == 0

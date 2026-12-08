package com.fenakhay.kwikibot.client.model.dump

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import platform.posix.FILE
import platform.posix.SEEK_SET
import platform.posix.fseeko

@OptIn(ExperimentalForeignApi::class)
internal actual fun seekTo(file: CPointer<FILE>, position: Long): Boolean =
    fseeko(file, position.convert(), SEEK_SET) == 0

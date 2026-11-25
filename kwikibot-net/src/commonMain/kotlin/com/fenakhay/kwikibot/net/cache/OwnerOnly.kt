package com.fenakhay.kwikibot.net.cache

import kotlinx.io.files.Path

/**
 * Makes [path] readable and writable by its owner alone, and a [directory] enterable by them alone, where the
 * file system has POSIX permissions; does nothing where it does not, or where the path is not this user's to
 * change.
 */
internal expect fun ownerOnly(path: Path, directory: Boolean)

/** `rwx------`, for a directory. */
internal const val OWNER_DIRECTORY_MODE: Int = 0x1C0

/** `rw-------`, for a file. */
internal const val OWNER_FILE_MODE: Int = 0x180

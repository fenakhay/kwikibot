package com.fenakhay.kwikibot.net.cache

import kotlinx.io.files.Path

/** Windows keeps a user's files private through the ACLs of their profile, not POSIX modes. */
internal actual fun ownerOnly(path: Path, directory: Boolean): Unit = Unit

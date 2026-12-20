package com.fenakhay.kwikibot.cli

/** What [error] says, or its name when it says nothing. */
internal fun messageOf(error: Throwable): String = error.message ?: error.toString()

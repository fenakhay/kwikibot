package com.fenakhay.kwikibot.cli

import kotlin.system.exitProcess

/** A failure ends the JVM with its status; a success lets it end on its own, once its threads are done. */
internal actual fun exitWith(status: Int) {
    exitWith(status, ::endJvm)
}

/** [exitWith], ending the JVM through [end]. */
internal fun exitWith(status: Int, end: (Int) -> Nothing) {
    if (status != 0) end(status)
}

/** Ends the JVM with [status]. */
@NotCoverable("ends the JVM, and the tests running in it")
private fun endJvm(status: Int): Nothing = exitProcess(status)

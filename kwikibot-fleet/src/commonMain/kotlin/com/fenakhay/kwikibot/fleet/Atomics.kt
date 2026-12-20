package com.fenakhay.kwikibot.fleet

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndUpdate
import kotlin.concurrent.atomics.update
import kotlin.concurrent.atomics.updateAndFetch

/**
 * Replaces the value with what [transform] makes of it and returns the one it replaced, trying again on the
 * newer value when another thread got there first.
 *
 * The standard `fetchAndUpdate` is inlined into its caller, retry and all, and only a race takes the retry.
 * Here it is in one place, where a test can take it.
 */
@OptIn(ExperimentalAtomicApi::class)
internal fun <T> AtomicReference<T>.fetchThenUpdate(transform: (T) -> T): T = fetchAndUpdate(transform)

/** As [fetchThenUpdate], returning the value [transform] made. */
@OptIn(ExperimentalAtomicApi::class)
internal fun <T> AtomicReference<T>.updateThenFetch(transform: (T) -> T): T = updateAndFetch(transform)

/** As [fetchThenUpdate] for a number, returning nothing. */
@OptIn(ExperimentalAtomicApi::class)
internal fun AtomicLong.change(transform: (Long) -> Long) {
    update(transform)
}

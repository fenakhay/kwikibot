package com.fenakhay.kwikibot.bot

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.updateAndFetch

/**
 * Replaces the value with what [transform] makes of it and returns what it made, trying again on the newer
 * value when another thread got there first.
 *
 * The standard `updateAndFetch` is inlined into its caller, retry and all, and only a race takes the retry.
 * Here it is in one place, where a test can take it.
 */
@OptIn(ExperimentalAtomicApi::class)
internal fun <T> AtomicReference<T>.updateThenFetch(transform: (T) -> T): T = updateAndFetch(transform)

/**
 * Makes [attempt] until one succeeds, as a lock another thread holds is asked for until it is let go.
 *
 * Only a lock held elsewhere takes a second attempt, so the loop is here, in one place, where a test can
 * stand in for whoever holds it.
 */
internal fun untilDone(attempt: () -> Boolean) {
    var done = attempt()
    while (!done) done = attempt()
}

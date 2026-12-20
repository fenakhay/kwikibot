package com.fenakhay.kwikibot.testkit

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.updateAndFetch

/**
 * Replaces the value with what [transform] makes of it and returns the one it made, trying again on the newer
 * value when another thread got there first.
 *
 * The standard `updateAndFetch` is inlined into its caller, retry and all, and only a race takes the retry.
 * Here it is in one place, where a test can take it.
 */
@OptIn(ExperimentalAtomicApi::class)
internal fun <T> AtomicReference<T>.updateThenFetch(transform: (T) -> T): T = updateAndFetch(transform)

/**
 * Replaces the value with the first of what [transition] makes of it and returns the second, trying again on
 * the newer value when another thread got there first, so the answer is the one to the value that was
 * replaced.
 */
@OptIn(ExperimentalAtomicApi::class)
internal fun <T, R> AtomicReference<T>.updateThenAnswer(transition: (T) -> Pair<T, R>): R {
    while (true) {
        val before = load()
        val [after, answer] = transition(before)
        if (compareAndSet(before, after)) return answer
    }
}

package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.transport.BeforeWrite
import com.fenakhay.kwikibot.net.transport.WriteWithheld
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * What lets a run write, shared by every kind of run: why it stopped, the cap on its writes, and the gate
 * each write passes through, which asks [policy] before the write and again right before it is sent.
 *
 * @param policy the stop policy asked before each write.
 * @param cap how many writes the run may make, or `null` for no cap.
 * @param concurrency how many writes may be under way at once.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class RunGate(private val policy: StopPolicy, private val cap: Int?, concurrency: Int) {

    private val writes = Semaphore(concurrency)

    private val claimed = AtomicInt(0)

    private val capReached = AtomicBoolean(false)

    /** Why the run must not write again; the first reason found wins. Reaching the cap is not one. */
    private val stopReason = AtomicReference<StopReason?>(null)

    /** Whether the run has stopped, for a reason or for reaching its cap. */
    val stopped: Boolean
        get() = stopReason.load() != null || capReached.load()

    /** Why the run stopped, for its report: its reason, [StopReason.POLICY] for the cap, or `null`. */
    val reason: StopReason?
        get() = stopReason.load() ?: StopReason.POLICY.takeIf { capReached.load() }

    /** Why a page was not attempted: the run's reason, or [StopReason.POLICY]. */
    val whyNotAttempted: StopReason
        get() = stopReason.load() ?: StopReason.POLICY

    /** Takes one of the writes the run may make, or says none are left and stops the run. */
    fun claim(): Boolean {
        val most = cap ?: return true
        if (claimed.fetchAndAdd(1) < most) return true
        capReached.store(true)
        return false
    }

    /** Records [reason] as why the run stopped, unless an earlier reason already did. */
    fun stopFor(reason: StopReason) {
        val _ = stopReason.compareAndSet(null, reason)
    }

    /** Records that the run must stop, if [error] means it must; see [stopReason]. */
    fun stopOn(error: WikiError) {
        error.stopReason()?.let { stopFor(it) }
    }

    /**
     * [write], once a write permit is held and the run may still write, or [notAttempted] when it may not.
     *
     * The policy is asked once the permit is held, and again by [BeforeWrite] right before each request that
     * writes, once the throttle and any retries let it go. A policy that says stop then withholds the
     * request, stops the run and gives [notAttempted]. Whatever else stopped the run since stops it too.
     * Reaching the cap does not: the writes it already allowed still go.
     */
    suspend fun <T> writing(notAttempted: () -> T, write: suspend () -> T): T = writes.withPermit {
        if (stopReason.load() != null) return@withPermit notAttempted()
        stopCheck(policy)?.let { reason ->
            stopFor(reason)
            return@withPermit notAttempted()
        }
        var withheld: StopReason? = null
        val stillAllowed = BeforeWrite {
            withheld = stopCheck(policy)
            withheld == null
        }
        try {
            withContext(stillAllowed) { write() }
        } catch (_: WriteWithheld) {
            stopFor(withheld ?: StopReason.POLICY)
            notAttempted()
        }
    }
}

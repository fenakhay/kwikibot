package com.fenakhay.kwikibot.net

import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Paces requests to one wiki.
 *
 * Reads and writes are paced separately. On top of that sits a penalty: when a server answers `429` or
 * reports replication lag it can ask for a pause, and that pause holds back reads and writes alike until it
 * elapses. Each such answer also doubles the spacing of both, up to eight times [read] and [write], and each
 * answer that goes through takes a tenth of the extra off again, so a wiki under strain is asked less often
 * until it recovers, whether or not it says how long to wait.
 *
 * Each request takes the next free slot of its kind and waits for it on its own. A pool of coroutines sharing
 * a throttle produces one evenly spaced stream of each kind rather than bursts, and a write waiting for its
 * slot holds up no read. Sharing one instance per wiki is the intended use.
 *
 * A wiki may also limit how often the account does one thing, such as edit or move pages. Once the transport
 * has learned those limits, after the wiki first refused a request for going too fast, the requests of each
 * limited action on that wiki are spaced so as to stay under its limit, on top of the pacing above.
 *
 * @param read the least time between the starts of two reads.
 * @param write the least time between the starts of two writes, which Wikimedia asks to be far longer.
 * @param timeSource must be the same clock the coroutines are scheduled on. In production that is the
 *   default; under `runTest` pass `testScheduler.timeSource`, or a throttle reading the real clock while
 *   `delay` advances virtual time will double-count every pause.
 */
public class Throttle(
    /** The least time between the starts of two reads. */
    public val read: Duration = DEFAULT_READ,
    /** The least time between the starts of two writes. */
    public val write: Duration = DEFAULT_WRITE,
    /** The clock the pacing is measured on, which the transport times its requests on too. */
    internal val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val mutex = Mutex()

    /** What every time below is measured from, since marks from an arbitrary clock cannot be compared. */
    private val origin: TimeMark = timeSource.markNow()

    /** The earliest moment the next read may start. */
    private var nextRead = Duration.ZERO

    /** The earliest moment the next write may start. */
    private var nextWrite = Duration.ZERO

    /** The end of any penalty. */
    private var penaltyUntil = Duration.ZERO

    /** How many times [read] and [write] apart requests are spaced now: 1 until a server asks for less. */
    internal var slowdown: Double = 1.0
        private set

    /**
     * The start of each pending or recent write: no read may start within [read] after one. Writes are few,
     * so this stays short.
     */
    private val writes = ArrayDeque<Duration>()

    /** The least time between two requests of one limited action on one wiki, by the key [limit] gave. */
    private val limits = mutableMapOf<String, Duration>()

    /** The earliest moment the next request of each limited action may start, by the same key. */
    private val nextLimited = mutableMapOf<String, Duration>()

    /**
     * Suspends until the next request of this [kind] may go out, and records it as sent.
     *
     * The slot is taken under the lock and waited for outside it, so callers of the other kind are not held
     * up behind this wait. A penalty asked for while this caller slept still applies to it. Cancellable: a
     * caller cancelled while it waits gives its slot back, unless a later caller already holds the next one.
     */
    public suspend fun acquire(kind: RequestKind) {
        acquireLimited(kind, null)
    }

    /**
     * [acquire] for a request of [action], such as `edit` or `upload`, to the wiki at [endpoint]: also kept
     * as far apart from the others of that action on that wiki as [limit] says, once it has.
     */
    public suspend fun acquire(kind: RequestKind, endpoint: ApiEndpoint, action: String) {
        acquireLimited(kind, keyOf(endpoint.apiUrl, action))
    }

    /**
     * [acquire], keeping requests of the action [limited] names as far apart as [limit] said, when it did.
     */
    private suspend fun acquireLimited(kind: RequestKind, limited: String?) {
        val slot = mutex.withLock { reserve(kind, limited) }

        try {
            if (slot.wait > Duration.ZERO) delay(slot.wait)
            val penalty = penaltyRemaining()
            if (penalty > Duration.ZERO) delay(penalty)
        } catch (e: CancellationException) {
            mutex.withLock { release(slot) }
            throw e
        }
    }

    /**
     * Takes the next slot of [kind] and says how long until it.
     *
     * A write is also traffic, so a read should not follow it instantly. Only a read that would land just
     * after a write is moved; a read due before a pending write still goes first.
     */
    private fun reserve(kind: RequestKind, limited: String?): Slot {
        val now = origin.elapsedNow()
        val next =
            when (kind) {
                RequestKind.READ -> nextRead
                RequestKind.WRITE -> nextWrite
            }
        val previousLimited = limited?.let { nextLimited[it] }
        val at = clearOfWrites(kind, maxOf(now, next, penaltyUntil, limitedFrom(limited)), now)
        val gap =
            when (kind) {
                RequestKind.READ -> read
                RequestKind.WRITE -> write
            } * slowdown

        val slot = Slot(kind, at, at - now, nextRead, nextWrite, gap, limited, previousLimited)
        limited?.let { key -> limits[key]?.let { nextLimited[key] = at + it } }
        when (kind) {
            RequestKind.READ -> nextRead = at + gap
            RequestKind.WRITE -> {
                nextWrite = at + gap
                writes.addLast(at)
            }
        }
        return slot
    }

    /**
     * [at], or for a read that would land just after a write, the end of that write's [read]. Writes too long
     * ago to matter are forgotten first.
     */
    private fun clearOfWrites(kind: RequestKind, at: Duration, now: Duration): Duration {
        while (writes.isNotEmpty() && writes.first() + read <= now) writes.removeFirst()
        if (kind != RequestKind.READ) return at
        var moved = at
        for (start in writes) if (moved >= start && moved < start + read) moved = start + read
        return moved
    }

    /** The earliest moment the action [limited] names may go again, or none when it is not limited. */
    private fun limitedFrom(limited: String?): Duration =
        limited?.takeIf { it in limits }?.let { nextLimited[it] } ?: Duration.ZERO

    /** Hands back a slot nobody has queued behind, so a cancelled caller costs the others nothing. */
    private fun release(slot: Slot) {
        val limited = slot.limited
        if (limited != null) releaseLimited(limited, slot)
        when (slot.kind) {
            RequestKind.READ -> if (nextRead == slot.at + slot.gap) nextRead = slot.previousRead
            RequestKind.WRITE ->
                if (nextWrite == slot.at + slot.gap) {
                    nextWrite = slot.previousWrite
                    writes.remove(slot.at)
                }
        }
    }

    /**
     * Hands back the turn [slot] took among the requests of the action [limited] names, unless a later caller
     * has queued behind it.
     */
    private fun releaseLimited(limited: String, slot: Slot) {
        val spacing = limits[limited] ?: return
        if (nextLimited[limited] != slot.at + spacing) return
        val previous = slot.previousLimited
        if (previous == null) {
            val _ = nextLimited.remove(limited)
        } else {
            nextLimited[limited] = previous
        }
    }

    /**
     * Holds back every subsequent request for [pause], because the server asked.
     *
     * Extends an existing penalty rather than shortening it, so overlapping `Retry-After` responses cannot
     * talk the client into going faster. A pause longer than ten minutes is cut to ten, so one wiki naming a
     * wait of years cannot stall every other wiki that shares this throttle.
     */
    public suspend fun penalize(pause: Duration) {
        if (pause <= Duration.ZERO) return
        mutex.withLock { penaltyUntil = maxOf(penaltyUntil, origin.elapsedNow() + serverWait(pause)) }
    }

    /**
     * Keeps requests of each action in [spacings], such as `edit`, on the wiki at [endpoint] at least that
     * far apart from now on, the stricter when one was already set. A transport sets these from the limits
     * the wiki sets on the account, once the wiki first refuses a request for going too fast; a bot may set
     * its own, such as one page move every ten seconds.
     */
    public suspend fun limit(endpoint: ApiEndpoint, spacings: Map<String, Duration>) {
        mutex.withLock {
            for ([action, spacing] in spacings) {
                val key = keyOf(endpoint.apiUrl, action)
                limits[key] = maxOf(limits[key] ?: Duration.ZERO, spacing)
            }
        }
    }

    /** Whether requests of [action] on the wiki at [apiUrl] are kept apart for a limit the wiki sets. */
    internal suspend fun isLimited(endpoint: ApiEndpoint, action: String): Boolean = mutex.withLock {
        keyOf(endpoint.apiUrl, action) in limits
    }

    /** Doubles the spacing of reads and writes, up to eight times, because the server is strained. */
    internal suspend fun slowDown() {
        mutex.withLock { slowdown = (slowdown * 2).coerceAtMost(MAX_SLOWDOWN) }
    }

    /** Takes a tenth of the extra spacing off again, because a request went through. */
    internal suspend fun recover() {
        if (slowdown == 1.0) return
        mutex.withLock { slowdown = (1 + (slowdown - 1) * RECOVERY).let { if (it < SETTLED) 1.0 else it } }
    }

    /** How long a request of this [kind] would have to wait right now. For diagnostics. */
    public fun peek(kind: RequestKind): Duration {
        val next =
            when (kind) {
                RequestKind.READ -> nextRead
                RequestKind.WRITE -> nextWrite
            }
        return maxOf(next - origin.elapsedNow(), penaltyRemaining(), Duration.ZERO)
    }

    private fun penaltyRemaining(): Duration =
        (penaltyUntil - origin.elapsedNow()).coerceAtLeast(Duration.ZERO)

    /** One caller's place in line: when it may go, and what the line was before it joined. */
    private class Slot(
        val kind: RequestKind,
        val at: Duration,
        val wait: Duration,
        val previousRead: Duration,
        val previousWrite: Duration,
        val gap: Duration,
        val limited: String?,
        val previousLimited: Duration?,
    )

    /** The pacing Wikimedia asks of bots, which is what this defaults to. */
    public companion object {
        /** Wikimedia asks bots to stay well under one read per second when running in parallel. */
        public val DEFAULT_READ: Duration = 100.milliseconds

        /** A conservative default write pace: six edits a minute. */
        public val DEFAULT_WRITE: Duration = 10.seconds

        /**
         * A fresh throttle with no pacing, for tests and self-hosted wikis.
         *
         * A function rather than a shared constant on purpose: a throttle carries the penalty a server asked
         * for, so a single shared instance would let one caller slow down another.
         */
        public fun unpaced(): Throttle = Throttle(Duration.ZERO, Duration.ZERO)

        /** The key [acquire] and [limit] know the limit of [action] on the wiki at [apiUrl] by. */
        private fun keyOf(apiUrl: String, action: String): String = "$apiUrl $action"

        private const val MAX_SLOWDOWN = 8.0
        private const val RECOVERY = 0.9
        private const val SETTLED = 1.01
    }
}

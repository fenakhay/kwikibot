package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.NotCoverable
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.delay
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Keeps two processes from fetching or removing the same release at once: a file beside it that only one can
 * create, holding who has it and when they last said they still do.
 *
 * Whoever holds the lock rewrites the time every [HEARTBEAT]. A lock not rewritten for [stale] belongs to a
 * process that is gone, as a fetch stopped with Ctrl-C leaves it, and is taken over. A holder whose lock was
 * taken over finds out at its next heartbeat and stops.
 */
internal class DumpLock
private constructor(
    private val path: Path,
    private val token: String,
    private val clock: Clock,
) {
    /**
     * Says this holder still has the lock.
     *
     * @throws IllegalStateException when another process has taken it over.
     */
    suspend fun beat() {
        check(holderOf(path) == token) { "another process took over $path" }
        writeWhole(path, contents(token, clock.now()))
    }

    /** Lets the lock go, unless another process has taken it over meanwhile. */
    fun release() {
        if (holderOf(path) == token) SystemFileSystem.delete(path, mustExist = false)
    }

    companion object {
        /** How often a holder says it still has the lock. */
        val HEARTBEAT: Duration = 15.seconds

        /** How long a lock goes unsaid before it counts as left behind. */
        val STALE: Duration = 2.minutes

        /** The lock of [set]'s release in [directory]. */
        fun pathOf(directory: Path, set: DumpSet): Path = Path(directory, ".${set.id}.lock")

        /**
         * Takes the lock at [path], taking it over when it was left behind.
         *
         * @throws IllegalStateException when another process holds it.
         */
        suspend fun acquire(path: Path, clock: Clock, stale: Duration = STALE): DumpLock {
            SystemFileSystem.createDirectories(path.parent!!)
            val token = Uuid.random().toString()
            if (!createNew(path)) {
                check(!isHeld(path, clock, stale)) {
                    "${path.parent} is being worked on by another process; try again once it is done, " +
                        "or remove $path if that process is gone"
                }
                takeOver(path)
            }
            writeWhole(path, contents(token, clock.now()))
            confirm(path, token)
            return DumpLock(path, token, clock)
        }

        /** Takes the lock at [path], which a process that is gone left behind. */
        @NotCoverable("only another process making the lock again between its removal and here fails this")
        private fun takeOver(path: Path) {
            SystemFileSystem.delete(path, mustExist = false)
            check(createNew(path)) { "another process took $path first" }
        }

        /** Makes sure the lock at [path] says [token] holds it, as it was just written to say. */
        @NotCoverable("only another process writing the lock between this writing it and here fails this")
        private fun confirm(path: Path, token: String) {
            check(holderOf(path) == token) { "another process took $path first" }
        }

        /** Whether a process holds the lock at [path] and said so within [stale]. */
        suspend fun isHeld(path: Path, clock: Clock, stale: Duration = STALE): Boolean {
            if (sizeOf(path) == null) return false
            val said =
                heartbeatOf(path)
                    ?: run {
                        delay(1.seconds)
                        heartbeatOf(path)
                    }
            return said != null && clock.now() - said < stale
        }

        private fun heartbeatOf(path: Path): Instant? =
            fieldOf(path, HEARTBEAT_KEY)?.let { runCatching { Instant.parse(it) }.getOrNull() }

        private fun holderOf(path: Path): String? = fieldOf(path, TOKEN)

        private fun fieldOf(path: Path, key: String): String? =
            readSmall(path)
                ?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
                ?.get(key)
                ?.let { it.jsonPrimitive.contentOrNull }

        private fun contents(token: String, now: Instant): String = buildJsonObject {
            put(TOKEN, token)
            put(HEARTBEAT_KEY, now.toString())
        }
            .toString()

        private const val TOKEN = "token"
        private const val HEARTBEAT_KEY = "heartbeat"
    }
}

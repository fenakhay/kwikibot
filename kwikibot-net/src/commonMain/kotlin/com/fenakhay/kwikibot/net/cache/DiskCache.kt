package com.fenakhay.kwikibot.net.cache

import com.fenakhay.kwikibot.net.fetchThenUpdate
import com.fenakhay.kwikibot.net.long
import com.fenakhay.kwikibot.net.obj
import com.fenakhay.kwikibot.net.transport.ApiRequest
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.kotlincrypto.hash.sha2.SHA256

/**
 * A [ResponseCache] on disk, one file per request.
 *
 * The key is a hash of the request parameters; the value is the response and the time it was stored. An entry
 * older than [ttl] is ignored and deleted. Stored as plain JSON so a cached response can be read directly
 * when diagnosing what a wiki returned.
 *
 * A cache that cannot be read or written is not an error: the request simply goes to the wiki. A corrupt or
 * unreadable entry must never be the reason a bot run fails.
 *
 * Expired entries are swept a shard at a time as entries are written, and only files in the cache's own
 * layout are ever swept, `xx/<hash>.json`, so [root] may be a directory that also holds other things.
 *
 * An entry can hold what only the logged-in account may read, so the directories the cache makes are its
 * owner's alone, `rwx------`, and each entry `rw-------`, where the file system has POSIX permissions. An
 * entry is written to a file of its own and moved into place, so a link someone left at its path is replaced
 * rather than written through. Give the cache a [root] that only the bot's account can write to: a shared
 * directory such as `/tmp` lets another user put entries there for the cache to serve.
 */
public class DiskCache(
    private val root: Path,
    private val ttl: Duration = DEFAULT_TTL,
    /**
     * Wall-clock time, not a monotonic one.
     *
     * A disk cache outlives the process that wrote it, and a monotonic reading means nothing to the next
     * process: the entry would look as though it were stored in the future.
     */
    private val clock: Clock = Clock.System,
) : ResponseCache {

    private val json = Json { ignoreUnknownKeys = true }

    /** Where the pass over the shards stands. The first starts at a shard picked at random. */
    @OptIn(ExperimentalAtomicApi::class)
    private val pass =
        AtomicReference(Pass(clock.now().toEpochMilliseconds(), SHARDS, Random.nextInt(SHARDS)))

    /**
     * The stored answer to [request], if there is a fresh one. A file that cannot be read, does not say when
     * it was written or what was answered, or is older than the time to live, is a miss. It is deleted so the
     * next run does not read it again.
     */
    override suspend fun get(request: ApiRequest): JsonObject? {
        if (!ResponseCache.isCacheable(request)) return null

        val file = fileFor(request)
        if (!SystemFileSystem.exists(file)) return null

        val entry = runCatching { json.parseToJsonElement(file.readText()).jsonObject }.getOrNull()
        val storedAt = entry?.long("storedAt")
        val response = entry?.obj("response")

        if (storedAt == null || response == null || !isFresh(storedAt)) {
            file.deleteQuietly()
            return null
        }

        return response
    }

    /**
     * Whether an entry written at [storedAt] may still be served.
     *
     * A negative age means the clock moved backwards, or the file came from another machine; either way its
     * age is meaningless and it is not to be trusted.
     */
    private fun isFresh(storedAt: Long): Boolean {
        val age = age(storedAt)
        return age >= Duration.ZERO && age <= ttl
    }

    /**
     * Stores [response] as the answer to [request], unless it is an error: storing one would serve the same
     * failure for hours.
     */
    override suspend fun put(request: ApiRequest, response: JsonObject) {
        if (!ResponseCache.isCacheable(request)) return
        if (response.containsKey("errors") || response.containsKey("error")) return

        val entry = buildJsonObject {
            put("storedAt", clock.now().toEpochMilliseconds())
            put("request", request.params.entries.joinToString("&") { "${it.key}=${it.value}" })
            put("response", response)
        }

        val _ = runCatching {
            val key = keyOf(request)
            val shard = shardOf(key)
            SystemFileSystem.createDirectories(shard)
            ownerOnly(root, directory = true)
            ownerOnly(shard, directory = true)
            write(shard, entryName(key), entry.toString())
        }
        sweepIfDue()
    }

    /**
     * Sweeps one shard for this write, so a large cache costs each write a small part of the walk rather than
     * one write all of it. A pass over all of them starts at a random shard, so that short runs reach them
     * all between them, and the next pass comes at most once per [ttl]. With no time to live there is nothing
     * to wait for an entry to outlast, so nothing is walked.
     */
    @OptIn(ExperimentalAtomicApi::class)
    private fun sweepIfDue() {
        if (!ttl.isPositive()) return
        val now = clock.now().toEpochMilliseconds()
        var due = false
        val before = pass.fetchThenUpdate { current ->
            val restarts = current.left == 0 && now - current.started >= ttl.inWholeMilliseconds
            val live = if (restarts) Pass(now, SHARDS, current.next) else current
            due = live.left > 0
            if (due) Pass(live.started, live.left - 1, live.next + 1) else live
        }
        if (!due) return

        val shard = before.next.mod(SHARDS).toByte().toHexString()
        val _ = runCatching { sweep(Path(root, shard), shard) }
    }

    /**
     * A pass over the shards: when it [started], in milliseconds since the epoch, how many shards it has
     * [left] to sweep, and which is [next], counted on from one pass to the one after.
     */
    private class Pass(val started: Long, val left: Int, val next: Int)

    /**
     * Deletes the entries of [shard] that are expired or unreadable, and nothing else that is in [directory].
     *
     * Reads only the start of each file, since `storedAt` is written first and a response can be large.
     */
    private fun sweep(directory: Path, shard: String) {
        if (SystemFileSystem.metadataOrNull(directory)?.isDirectory != true) return
        for (child in SystemFileSystem.list(directory)) {
            val isEntry =
                child.name.startsWith(shard) &&
                    ENTRY_NAME.matches(child.name) &&
                    SystemFileSystem.metadataOrNull(child)?.isRegularFile == true
            if (isEntry) {
                val storedAt = STORED_AT.find(child.readStart())?.let { it.groupValues[1].toLongOrNull() }
                if (storedAt == null || !isFresh(storedAt)) child.deleteQuietly()
            }
        }
    }

    private fun Path.readStart(): String =
        SystemFileSystem.source(this).use { source ->
            val start = Buffer()
            val _ = source.readAtMostTo(start, ENTRY_START_BYTES)
            start.readString()
        }

    /** Removes every entry. */
    public fun clear() {
        val _ = runCatching { if (SystemFileSystem.exists(root)) deleteBelow(root) }
    }

    /** Deletes everything inside [directory], leaving the directory itself. */
    private fun deleteBelow(directory: Path) {
        for (child in SystemFileSystem.list(directory)) {
            if (SystemFileSystem.metadataOrNull(child)?.isDirectory == true) deleteBelow(child)
            SystemFileSystem.delete(child, mustExist = false)
        }
    }

    /**
     * The file one request maps to.
     *
     * Sharded by the first two characters of the hash, because a flat directory of a hundred thousand files
     * is slow on every filesystem that matters.
     */
    private fun fileFor(request: ApiRequest): Path {
        val key = keyOf(request)
        return Path(shardOf(key), entryName(key))
    }

    /** The directory the entry stored under [key] is in. */
    private fun shardOf(key: String): Path = Path(root, key.take(2))

    /** The name of the file the entry stored under [key] is in. */
    private fun entryName(key: String): String = "$key.json"

    /**
     * The hash [request] is stored under. Its parameters are sorted first, so two requests differing only in
     * the order their parameters were built in share one entry. Each name and value is written with its
     * length first, so a value holding `&` or `=` cannot read as another parameter.
     */
    private fun keyOf(request: ApiRequest): String {
        val canonical =
            request.params.entries
                .sortedBy { it.key }
                .joinToString("&") { [name, value] ->
                    "${name.length}:$name=${value.length}:$value"
                }

        return SHA256().digest(canonical.encodeToByteArray()).toHexString().take(KEY_LENGTH)
    }

    /** How long ago an entry was stored. */
    private fun age(storedAt: Long): Duration = (clock.now().toEpochMilliseconds() - storedAt).milliseconds

    private fun Path.deleteQuietly() {
        val _ = runCatching { SystemFileSystem.delete(this, mustExist = false) }
    }

    private fun Path.readText(): String = SystemFileSystem.source(this).buffered().use { it.readString() }

    /**
     * Writes [text] to a file of its own in [directory], made its owner's alone, and moves it to [name]
     * there. The move replaces whatever is at that path, a link included, instead of opening it.
     */
    private fun write(directory: Path, name: String, text: String) {
        val written = Path(directory, "$name.${Random.nextLong().toULong().toString(HEX)}.tmp")
        try {
            SystemFileSystem.sink(written).buffered().use { it.writeString(text) }
            ownerOnly(written, directory = false)
            SystemFileSystem.atomicMove(written, Path(directory, name))
        } finally {
            written.deleteQuietly()
        }
    }

    /** How long an entry stays usable, and how its file is named. */
    public companion object {
        /** Long enough for a day of development, short enough that a wiki is not stale. */
        public val DEFAULT_TTL: Duration = 12.hours

        /** Hex characters of the hash used as the file name. 128 bits is plenty. */
        private const val ENTRY_START_BYTES = 64L
        private val STORED_AT = Regex("""^\{"storedAt":(\d+)""")
        private const val KEY_LENGTH = 32
        private const val HEX = 16
        private const val SHARDS = 256
        private val ENTRY_NAME = Regex("""[0-9a-f]{32}\.json""")
    }
}

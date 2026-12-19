package com.fenakhay.kwikibot.net.cache

import com.fenakhay.kwikibot.net.temporaryDirectory
import com.fenakhay.kwikibot.net.transport.ApiRequest
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlinx.serialization.json.JsonObject

/** When a disk cache walks its shards for what has expired, and what it leaves alone on the way. */
class DiskCacheSweepTest {

    private class FixedClock(var now: Instant = Instant.parse("2026-09-01T12:00:00Z")) : Clock {
        override fun now(): Instant = now

        fun advance(by: Duration) {
            now += by
        }
    }

    private val answer = JsonObject(emptyMap())

    private val expired = """{"storedAt":0,"response":{}}"""

    private fun tempRoot(): Path = temporaryDirectory("kwikibot-cache-sweep")

    private fun entryName(shard: String): String = shard.padEnd(32, '0') + ".json"

    private fun Path.write(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }

    /** One write for each shard, which is what a pass over all of them takes. */
    private suspend fun DiskCache.writeAPass(titled: String) {
        repeat(SHARDS) { put(ApiRequest.of("query", "titles" to "$titled $it"), answer) }
    }

    @Test
    fun `once every shard has been swept nothing more is until the time to live has passed`() = runTest {
        val root = tempRoot()
        val clock = FixedClock()
        val cache = DiskCache(root, ttl = 1.hours, clock = clock)
        cache.writeAPass("first")
        SystemFileSystem.createDirectories(Path(root, "cd"))
        val late = Path(root, "cd", entryName("cd")).also { it.write(expired) }

        cache.writeAPass("too soon")
        val keptWhileNotDue = SystemFileSystem.exists(late)
        clock.advance(1.hours)
        cache.writeAPass("due")

        keptWhileNotDue shouldBe true
        SystemFileSystem.exists(late) shouldBe false
    }

    @Test
    fun `a file where a shard would be and a directory named as an entry are left as they are`() = runTest {
        val root = tempRoot()
        val clock = FixedClock()
        val cache = DiskCache(root, ttl = 1.hours, clock = clock)
        val file = Path(root, "ab").also { it.write("not a directory") }
        val directory = Path(root, "cd", entryName("cd")).also { SystemFileSystem.createDirectories(it) }

        clock.advance(2.hours)
        cache.writeAPass("any")

        SystemFileSystem.metadataOrNull(file)?.isRegularFile shouldBe true
        SystemFileSystem.metadataOrNull(directory)?.isDirectory shouldBe true
    }

    @Test
    fun `an entry stored at a time too long to be a number is swept as unreadable`() = runTest {
        val root = tempRoot()
        val cache = DiskCache(root, ttl = 1.hours, clock = FixedClock())
        SystemFileSystem.createDirectories(Path(root, "ef"))
        val odd = Path(root, "ef", entryName("ef")).also { it.write("""{"storedAt":${"9".repeat(30)}}""") }

        cache.writeAPass("any")

        SystemFileSystem.exists(odd) shouldBe false
    }

    @Test
    fun `clearing a cache whose directory was never made makes nothing`() {
        val never = Path(tempRoot(), "never-made")

        DiskCache(never).clear()

        SystemFileSystem.exists(never) shouldBe false
    }

    private companion object {
        const val SHARDS = 256
    }
}

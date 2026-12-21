package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

class DumpLockTest {

    private var now = Instant.parse("2026-12-17T20:00:00Z")

    private val clock =
        object : Clock {
            override fun now(): Instant = now
        }

    private val path = Path(temporaryDirectory("lock"), "release", ".current.lock")

    @Test
    fun `a lock is held while it beats and let go after`() = runTest {
        val lock = DumpLock.acquire(path, clock)

        DumpLock.isHeld(path, clock) shouldBe true
        now += 3.minutes
        DumpLock.isHeld(path, clock) shouldBe false
        lock.beat()
        DumpLock.isHeld(path, clock) shouldBe true
        shouldThrow<IllegalStateException> { DumpLock.acquire(path, clock) }.message.orEmpty() shouldContain
            "another process"
        lock.release()
        sizeOf(path).shouldBeNull()
        DumpLock.isHeld(path, clock) shouldBe false
    }

    @Test
    fun `a lock another process took over stops its old holder and is not let go by it`() = runTest {
        val lock = DumpLock.acquire(path, clock)
        write("""{"token": "other", "heartbeat": "$now"}""")

        shouldThrow<IllegalStateException> { lock.beat() }
        lock.release()

        sizeOf(path).shouldNotBeNull()
    }

    @Test
    fun `a lock that cannot be read is taken over`() = runTest {
        SystemFileSystem.createDirectories(path.parent!!)
        for (text in listOf("not json", """{"token": "other"}""", """{"heartbeat": "yesterday"}""")) {
            write(text)

            DumpLock.isHeld(path, clock) shouldBe false
            DumpLock.acquire(path, clock).release()
        }
    }

    @Test
    fun `a lock whose holder or time is an object is taken over and stops its old holder`() = runTest {
        val lock = DumpLock.acquire(path, clock)
        write("""{"token": {"id": "other"}, "heartbeat": {"at": "$now"}}""")

        DumpLock.isHeld(path, clock) shouldBe false
        shouldThrow<IllegalStateException> { lock.beat() }.message.orEmpty() shouldContain "took over"
        lock.release()
        sizeOf(path).shouldNotBeNull()
        DumpLock.acquire(path, clock).release()
        sizeOf(path).shouldBeNull()
    }

    @Test
    fun `a lock whose file is gone is neither beaten nor let go`() = runTest {
        val lock = DumpLock.acquire(path, clock)
        SystemFileSystem.delete(path)

        shouldThrow<IllegalStateException> { lock.beat() }.message.orEmpty() shouldContain "took over"
        lock.release()
        sizeOf(path).shouldBeNull()
    }

    private fun write(text: String) {
        SystemFileSystem.sink(path).buffered().use { it.write(text.encodeToByteArray()) }
    }
}

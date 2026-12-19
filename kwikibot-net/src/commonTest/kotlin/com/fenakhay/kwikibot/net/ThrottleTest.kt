package com.fenakhay.kwikibot.net

import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

class ThrottleTest {

    @Test
    fun `the first request goes out immediately`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        throttle.acquire(RequestKind.READ)

        currentTime shouldBe 0
    }

    @Test
    fun `consecutive reads are spaced by the read delay`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        repeat(3) { throttle.acquire(RequestKind.READ) }

        currentTime shouldBe 200
    }

    @Test
    fun `writes are paced separately and far more slowly`() = runTest {
        val throttle =
            Throttle(
                read = 100.milliseconds,
                write = 10.seconds,
                timeSource = testScheduler.timeSource,
            )

        throttle.acquire(RequestKind.WRITE)
        throttle.acquire(RequestKind.WRITE)

        currentTime shouldBe 10_000
    }

    @Test
    fun `a read is not held up by a write waiting out its own pace`() = runTest {
        val throttle =
            Throttle(read = 100.milliseconds, write = 10.seconds, timeSource = testScheduler.timeSource)
        throttle.acquire(RequestKind.WRITE)

        val write = async {
            throttle.acquire(RequestKind.WRITE)
            currentTime
        }
        val read = async {
            throttle.acquire(RequestKind.READ)
            currentTime
        }

        read.await() shouldBe 100
        write.await() shouldBe 10_000
    }

    @Test
    fun `concurrent reads each get their own slot evenly spaced`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        val starts =
            List(3) {
                    async {
                        throttle.acquire(RequestKind.READ)
                        currentTime
                    }
                }
                .awaitAll()

        starts.sorted() shouldBe listOf(0L, 100L, 200L)
    }

    @Test
    fun `a caller cancelled while it waits gives its slot back`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)
        throttle.acquire(RequestKind.READ)

        val abandoned = async { throttle.acquire(RequestKind.READ) }
        testScheduler.runCurrent()
        abandoned.cancelAndJoin()
        throttle.acquire(RequestKind.READ)

        currentTime shouldBe 100
    }

    @Test
    fun `a write cancelled while it waits gives its slot back`() = runTest {
        val throttle =
            Throttle(read = 100.milliseconds, write = 10.seconds, timeSource = testScheduler.timeSource)
        throttle.acquire(RequestKind.WRITE)

        val abandoned = async { throttle.acquire(RequestKind.WRITE) }
        testScheduler.runCurrent()
        throttle.peek(RequestKind.WRITE) shouldBe 20.seconds
        abandoned.cancelAndJoin()

        throttle.peek(RequestKind.WRITE) shouldBe 10.seconds
        throttle.acquire(RequestKind.WRITE)
        currentTime shouldBe 10_000
    }

    @Test
    fun `an action the wiki limits is kept to its limit and nothing else is held up`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val wiki = ApiEndpoint("w.example")
        throttle.limit(wiki, mapOf("edit" to 2.seconds))
        throttle.limit(wiki, mapOf("edit" to 6.seconds, "move" to 1.seconds))
        throttle.limit(wiki, mapOf("edit" to 3.seconds))

        throttle.acquire(RequestKind.WRITE, wiki, "edit")
        throttle.acquire(RequestKind.WRITE, wiki, "edit")
        val edited = currentTime
        throttle.acquire(RequestKind.WRITE, wiki, "purge")
        throttle.acquire(RequestKind.WRITE, ApiEndpoint("other.example"), "edit")
        throttle.acquire(RequestKind.WRITE)

        edited shouldBe 6_000
        currentTime shouldBe 6_000
        throttle.isLimited(wiki, "edit") shouldBe true
        throttle.isLimited(wiki, "purge") shouldBe false
    }

    @Test
    fun `a limited action cancelled while it waits gives its slot back`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val wiki = ApiEndpoint("w.example")
        throttle.limit(wiki, mapOf("edit" to 5.seconds))
        throttle.acquire(RequestKind.WRITE, wiki, "edit")

        val abandoned = async { throttle.acquire(RequestKind.WRITE, wiki, "edit") }
        testScheduler.runCurrent()
        abandoned.cancelAndJoin()
        throttle.acquire(RequestKind.WRITE, wiki, "edit")

        currentTime shouldBe 5_000
    }

    @Test
    fun `a slot is not given back once a later caller has queued behind it`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)
        throttle.acquire(RequestKind.READ)

        val abandoned = async { throttle.acquire(RequestKind.READ) }
        val queued = async {
            throttle.acquire(RequestKind.READ)
            currentTime
        }
        testScheduler.runCurrent()
        abandoned.cancelAndJoin()

        queued.await() shouldBe 200
    }

    @Test
    fun `a penalty asked for while a caller waits still holds it back`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)
        throttle.acquire(RequestKind.READ)

        val waiting = async {
            throttle.acquire(RequestKind.READ)
            currentTime
        }
        testScheduler.runCurrent()
        throttle.penalize(5.seconds)

        waiting.await() shouldBe 5_000
    }

    @Test
    fun `a write also paces the read that follows it`() = runTest {
        val throttle =
            Throttle(
                read = 100.milliseconds,
                write = 10.seconds,
                timeSource = testScheduler.timeSource,
            )

        throttle.acquire(RequestKind.WRITE)
        throttle.acquire(RequestKind.READ)

        currentTime shouldBe 100
    }

    @Test
    fun `a wait requested by the server holds back reads and writes alike`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        throttle.penalize(5.seconds)
        throttle.acquire(RequestKind.READ)

        currentTime shouldBe 5_000
    }

    @Test
    fun `a pause of nothing or less holds nothing back`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        throttle.penalize(Duration.ZERO)
        throttle.penalize((-5).seconds)
        throttle.acquire(RequestKind.READ)

        currentTime shouldBe 0
    }

    @Test
    fun `a longer penalty wins and a shorter one cannot cut it short`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        throttle.penalize(30.seconds)
        throttle.penalize(1.seconds)
        throttle.acquire(RequestKind.READ)

        currentTime shouldBe 30_000
    }

    @Test
    fun `concurrent callers are serialized into one evenly spaced stream`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        List(5) { async { throttle.acquire(RequestKind.READ) } }.awaitAll()

        currentTime shouldBe 400
    }

    @Test
    fun `a throttle paces as Wikimedia asks unless told otherwise`() {
        val throttle = Throttle()

        throttle.read shouldBe Throttle.DEFAULT_READ
        throttle.write shouldBe Throttle.DEFAULT_WRITE
        Throttle.DEFAULT_READ shouldBe 100.milliseconds
        Throttle.DEFAULT_WRITE shouldBe 10.seconds
    }

    @Test
    fun `a throttle with no delay never waits`() = runTest {
        repeat(10) { Throttle.unpaced().acquire(RequestKind.READ) }

        currentTime shouldBe 0
    }

    @Test
    fun `peek reports the wait without consuming a slot`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

        throttle.acquire(RequestKind.READ)

        throttle.peek(RequestKind.READ) shouldBe 100.milliseconds
        currentTime shouldBe 0
    }

    @Test
    fun `a strained server doubles the spacing up to eight times and answers that go through ease it back`() =
        runTest {
            val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)

            repeat(5) { throttle.slowDown() }
            throttle.slowdown shouldBe 8.0
            repeat(2) { throttle.acquire(RequestKind.READ) }
            currentTime shouldBe 800

            throttle.recover()
            throttle.slowdown shouldBe 1 + 7 * 0.9
            repeat(80) { throttle.recover() }
            throttle.slowdown shouldBe 1.0
            throttle.recover()
            throttle.slowdown shouldBe 1.0
        }

    @Test
    fun `a read already due past a write's quiet time is not moved again`() = runTest {
        val throttle =
            Throttle(read = 100.milliseconds, write = 10.seconds, timeSource = testScheduler.timeSource)
        throttle.acquire(RequestKind.WRITE)

        val reads =
            List(2) {
                async {
                    throttle.acquire(RequestKind.READ)
                    currentTime
                }
            }

        reads.awaitAll() shouldBe listOf(100L, 200L)
    }

    @Test
    fun `a write cancelled with another queued behind it keeps its slot`() = runTest {
        val throttle =
            Throttle(read = 100.milliseconds, write = 10.seconds, timeSource = testScheduler.timeSource)
        throttle.acquire(RequestKind.WRITE)

        val abandoned = async { throttle.acquire(RequestKind.WRITE) }
        val queued = async {
            throttle.acquire(RequestKind.WRITE)
            currentTime
        }
        testScheduler.runCurrent()
        abandoned.cancelAndJoin()

        queued.await() shouldBe 20_000
    }

    @Test
    fun `an action with no limit set that is cancelled while it waits gives back its slot`() = runTest {
        val throttle = Throttle(read = 100.milliseconds, timeSource = testScheduler.timeSource)
        val wiki = ApiEndpoint("w.example")
        throttle.acquire(RequestKind.READ, wiki, "purge")

        val abandoned = async { throttle.acquire(RequestKind.READ, wiki, "purge") }
        testScheduler.runCurrent()
        abandoned.cancelAndJoin()
        throttle.acquire(RequestKind.READ, wiki, "purge")

        currentTime shouldBe 100
        throttle.isLimited(wiki, "purge") shouldBe false
    }

    @Test
    fun `the first of a limited action cancelled while it waits out a penalty leaves the action free`() =
        runTest {
            val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
            val wiki = ApiEndpoint("w.example")
            throttle.limit(wiki, mapOf("edit" to 5.seconds))
            throttle.penalize(1.seconds)

            val abandoned = async { throttle.acquire(RequestKind.WRITE, wiki, "edit") }
            testScheduler.runCurrent()
            abandoned.cancelAndJoin()
            throttle.acquire(RequestKind.WRITE, wiki, "edit")

            currentTime shouldBe 1_000
        }

    @Test
    fun `a limited action cancelled with another queued behind it keeps its turn`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val wiki = ApiEndpoint("w.example")
        throttle.limit(wiki, mapOf("edit" to 5.seconds))
        throttle.acquire(RequestKind.WRITE, wiki, "edit")

        val abandoned = async { throttle.acquire(RequestKind.WRITE, wiki, "edit") }
        val queued = async {
            throttle.acquire(RequestKind.WRITE, wiki, "edit")
            currentTime
        }
        testScheduler.runCurrent()
        abandoned.cancelAndJoin()

        queued.await() shouldBe 10_000
    }

    @Test
    fun `a request cancelled after its action was limited under it gives no turn back`() = runTest {
        val throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource)
        val wiki = ApiEndpoint("w.example")
        throttle.penalize(1.seconds)

        val abandoned = async { throttle.acquire(RequestKind.WRITE, wiki, "edit") }
        testScheduler.runCurrent()
        throttle.limit(wiki, mapOf("edit" to 5.seconds))
        abandoned.cancelAndJoin()
        repeat(2) { throttle.acquire(RequestKind.WRITE, wiki, "edit") }

        currentTime shouldBe 6_000
    }
}

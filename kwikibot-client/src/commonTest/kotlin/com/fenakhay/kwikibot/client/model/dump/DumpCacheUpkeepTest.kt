package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** Checking, pruning and removing what a cache holds, and what it will not touch. */
class DumpCacheUpkeepTest {

    private val server = DumpServer()

    private fun nameOn(date: LocalDate, page: Int = 1) = "w-$date-p${page}p$page.xml"

    private suspend fun DumpCache.fetchOn(date: LocalDate, pages: Int = 1): CachedDump =
        fetch(
            server.release(
                date,
                *Array(pages) { nameOn(date, it + 1) to server.dump(it + 1, "Page ${it + 1}", "text") },
            ),
            server.dumps,
        )

    @Test
    fun `checking a release passes over a file that is not there`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val dump = cache.fetchOn(LocalDate(2026, 11, 1), pages = 2)
        SystemFileSystem.delete(dump.files.first())
        val heard = mutableListOf<DumpProgress>()

        cache.verify(dump, heard::add) shouldBe emptyList()

        heard.map { it.filesDone } shouldBe listOf(1, 2)
        heard.last().bytes shouldBe dump.size
        dump.missing shouldBe listOf(nameOn(LocalDate(2026, 11, 1)))
    }

    @Test
    fun `pruning keeps the newest release by default and then the newest that fit`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val days = listOf(LocalDate(2026, 9, 1), LocalDate(2026, 10, 1), LocalDate(2026, 11, 1))
        val one = days.map { cache.fetchOn(it) }.first().size

        cache.prune(dryRun = true).map { it.date } shouldBe listOf(days[1], days[0])
        cache.prune(keep = 2, maxBytes = one, dryRun = true).map { it.date } shouldBe days.take(2)
        cache.prune(keep = 3, maxBytes = one * 3).shouldBeEmpty()
        shouldThrow<IllegalArgumentException> { cache.prune(keep = -1) }.message shouldBe
            "keep cannot be negative"
    }

    @Test
    fun `a cache removes only its own releases and nothing in a directory it only reads`() = runTest {
        val elsewhere = DumpCache(temporaryDirectory("dumps"), emptyList())
        val theirs = elsewhere.fetchOn(LocalDate(2026, 11, 1))
        val root = temporaryDirectory("dumps")
        val shared = Path(root, "other")
        val cache = DumpCache(root, listOf(shared, Path("kwikibot-nowhere-${Uuid.random()}")))
        val ours = cache.fetchOn(LocalDate(2026, 11, 1))

        shouldThrow<IllegalArgumentException> { cache.remove(theirs) }.message.orEmpty() shouldContain
            "is not in the cache at $root"
        shouldThrow<IllegalArgumentException> { cache.remove(ours) }.message.orEmpty() shouldContain
            "in a directory the cache only reads"
        DumpCache(root, listOf(Path("kwikibot-nowhere-${Uuid.random()}"))).remove(ours)
        SystemFileSystem.exists(Path(root, "other")) shouldBe false
    }

    @Test
    fun `a file where the cache keeps a directory is passed over`() = runTest {
        val root = temporaryDirectory("dumps")
        server.write(Path(root, "other"), "not a directory".encodeToByteArray())
        server.write(Path(root, "w"), "not a directory".encodeToByteArray())

        DumpCache(root, emptyList()).list().shouldBeEmpty()
    }

    @Test
    fun `a path is under a directory whichever separator the system writes`() {
        isUnder("/srv/dumps/w", "/srv/dumps") shouldBe true
        isUnder("C:\\dumps\\w", "C:\\dumps") shouldBe true
        isUnder("/srv/dumpster/w", "/srv/dumps") shouldBe false
    }
}

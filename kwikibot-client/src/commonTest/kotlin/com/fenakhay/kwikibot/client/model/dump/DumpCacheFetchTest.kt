package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** Fetching into a cache when part of a release is somewhere already, or the disk says little of itself. */
class DumpCacheFetchTest {

    private val server = DumpServer()
    private val date = LocalDate(2026, 11, 1)
    private val name = "w-2026-11-01-p1p1.xml"

    private fun fileRequests() = server.asked.count { it.endsWith(name) }

    @Test
    fun `a release a read-only directory lacks or holds only in part is fetched into the cache`() = runTest {
        val release = server.release(date, name to server.dump(1, "Volcano", "lava"))
        val partial = temporaryDirectory("public")
        val incomplete = DumpCache(partial, emptyList()).fetch(release, server.dumps)
        SystemFileSystem.delete(incomplete.files.single())
        val root = temporaryDirectory("dumps")

        val dump = DumpCache(root, listOf(temporaryDirectory("empty"), partial)).fetch(release, server.dumps)

        dump.isReadOnly shouldBe false
        dump.isComplete shouldBe true
        dump.directory.toString() shouldStartWith root.toString()
    }

    @Test
    fun `the newest release is fetched once and given from disk after that`() = runTest {
        server.release(date, name to server.dump(1, "Volcano", "lava"))
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())

        cache.fetchLatest("w", server.dumps).date shouldBe date
        cache.fetchLatest("w", server.dumps).isComplete shouldBe true

        fileRequests() shouldBe 1
    }

    @Test
    fun `a release of unknown sizes on disk already is not fetched again`() = runTest {
        val release = server.release(date, name to server.dump(1, "Volcano", "lava"), sized = false)
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val heard = mutableListOf<DumpProgress>()

        cache.fetch(release, server.dumps)
        cache.fetch(release, server.dumps, heard::add).isComplete shouldBe true

        fileRequests() shouldBe 1
        heard shouldBe emptyList()
    }

    @Test
    fun `what an earlier fetch left of a file counts toward the room it needs`() = runTest {
        val body = server.dump(1, "Volcano", "lava")
        val release = server.release(date, name to body)
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val directory = Path(cache.root, release.directory)
        SystemFileSystem.createDirectories(directory)
        server.write(Path(directory, ".$name.part"), body.copyOf(10))
        cache.freeSpace = { body.size - 10L }

        cache.fetch(release, server.dumps).isComplete shouldBe true
    }

    @Test
    fun `a disk that cannot say how much room it has is not held to any`() = runTest {
        val release = server.release(date, name to server.dump(1, "Volcano", "lava"))
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        cache.freeSpace = { 0L }

        shouldThrow<IllegalStateException> { cache.fetch(release, server.dumps) }
            .message
            .orEmpty() shouldContain "0 free"
        cache.freeSpace = { null }
        cache.fetch(release, server.dumps).isComplete shouldBe true
    }

    @Test
    fun `a file listed with no sum cannot be fetched`() = runTest {
        val cache = DumpCache(temporaryDirectory("dumps"), emptyList())
        val unsummed = DumpRelease("w", DumpSet.Export.CURRENT, date, listOf(DumpFile(name, 4)))

        shouldThrow<IllegalArgumentException> { cache.fetch(unsummed, server.dumps) }.message shouldBe
            "$name has no checksum to download it against"
    }
}

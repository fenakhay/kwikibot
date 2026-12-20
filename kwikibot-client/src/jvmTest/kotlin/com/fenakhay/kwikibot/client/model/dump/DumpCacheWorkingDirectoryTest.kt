package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** A cache kept in the working directory itself, which an empty path names. */
class DumpCacheWorkingDirectoryTest {

    private val server = DumpServer()

    @Test
    fun `removing a cache's only release leaves nothing of it in the working directory`() = runTest {
        val top = File("other")
        check(!top.exists()) { "the working directory already holds ${top.absolutePath}" }
        try {
            val cache = DumpCache(Path(""), emptyList())
            val date = LocalDate(2026, 11, 1)
            val dump =
                cache.fetch(
                    server.release(date, "w-$date-p1p1.xml" to server.dump(1, "Page", "text")),
                    server.dumps,
                )

            cache.remove(dump)

            SystemFileSystem.exists(Path(top.path)) shouldBe false
        } finally {
            top.deleteRecursively()
        }
    }
}

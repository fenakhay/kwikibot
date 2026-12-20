package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.internal.temporaryDirectory
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.ktor.utils.io.ByteReadChannel
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.files.SystemFileSystem

class SpoolTest {

    private val kinds =
        listOf("a file" to { FileSpool("kwikibot-spool-test") }, "memory" to { MemorySpool() })

    @Test
    fun `what was filled in is read back a line at a time whatever ends the lines`() = runTest {
        for ([kind, spool] in kinds) {
            spool().use { spooled ->
                spooled.fill(ByteReadChannel("first\nsecond\r\nthird"))

                Pair(kind, spooled.lines().toList()) shouldBe Pair(kind, listOf("first", "second", "third"))
            }
        }
    }

    @Test
    fun `a line longer than any title is refused rather than read whole`() = runTest {
        for ([_, spool] in kinds) {
            spool().use { spooled ->
                spooled.fill(ByteReadChannel("short\n" + "x".repeat(70_000) + "\nlast"))

                val lines = spooled.lines().iterator()
                lines.next() shouldBe "short"
                assertFailsWith<IOException> { lines.next() }
            }
        }
    }

    @Test
    fun `an answer longer than a spool takes is refused`() = runTest {
        val small = listOf(FileSpool("kwikibot-spool-test", maxBytes = 8), MemorySpool(maxBytes = 8))
        for (spooled in small) {
            spooled.use {
                it.fill(ByteReadChannel("12345678"))
                it.lines().toList() shouldBe listOf("12345678")
            }
        }

        for (spooled in listOf(FileSpool("kwikibot-spool-test", maxBytes = 8), MemorySpool(maxBytes = 8))) {
            spooled.use {
                assertFailsWith<IOException> { it.fill(ByteReadChannel("123456789")) }.message shouldBe
                    "the answer is longer than 8 bytes"
            }
        }
    }

    @Test
    fun `an empty answer reads back as no lines`() = runTest {
        for ([_, spool] in kinds) {
            spool().use { spooled ->
                spooled.fill(ByteReadChannel(ByteArray(0)))

                spooled.lines().toList().shouldBeEmpty()
            }
        }
    }

    @Test
    fun `a file spool keeps its file in the temporary directory until closed`() = runTest {
        val prefix = "kwikibot-spool-closed-${Random.nextLong().toULong()}"
        fun files() = SystemFileSystem.list(temporaryDirectory).filter { it.name.startsWith(prefix) }

        FileSpool(prefix).use { spooled ->
            spooled.fill(ByteReadChannel("kept until closed"))
            files() shouldHaveSize 1
            spooled.lines().first() shouldBe "kept until closed"
        }

        files().shouldBeEmpty()
    }

    @Test
    fun `the temporary directory is an absolute path to a directory`() {
        temporaryDirectory.isAbsolute shouldBe true
        SystemFileSystem.metadataOrNull(temporaryDirectory)?.isDirectory shouldBe true
    }

    @Test
    fun `the platform's spool round-trips too`() = runTest {
        spool("kwikibot-spool-platform").use { spooled ->
            spooled.fill(ByteReadChannel("only line"))

            spooled.lines().toList() shouldBe listOf("only line")
        }
    }
}

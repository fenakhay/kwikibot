package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.files.FileNotFoundException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** The small file operations a cache is built on, where the disk does not go along. */
class DumpFilesTest {

    @Test
    fun `a directory is no file and has no length`() {
        sizeOf(temporaryDirectory("files")).shouldBeNull()
    }

    @Test
    fun `a disk nothing on the way to a path is on has no room to tell of`() {
        freeBytes(Path("kwikibot-nowhere-${Uuid.random()}", "dumps")).shouldBeNull()
    }

    @Test
    fun `a dump to read at any position that is not there is refused`() {
        val missing = Path(temporaryDirectory("files"), "missing.xml.bz2")

        shouldThrow<FileNotFoundException> { openRandomAccess(missing) }.message shouldBe
            "no such file: $missing"
    }

    @Test
    fun `a file that cannot be moved into place is tried again and then given up and cleaned away`() =
        runTest {
            val directory = temporaryDirectory("files")
            val taken = Path(directory, "taken")
            SystemFileSystem.createDirectories(Path(taken, "inside"))

            shouldThrow<IOException> { writeWhole(taken, "text") }

            SystemFileSystem.list(directory).map { it.name } shouldBe listOf("taken")
        }
}

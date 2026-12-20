package com.fenakhay.kwikibot.bot

import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** Files a bot writes, named with a directory or without one. */
class FilesTest {

    @Test
    fun `a file named without a directory is written in the directory the bot runs in`() {
        val file = Path("kwikibot-files-${Random.nextLong().toULong()}.txt")
        try {
            file.writeText("lava")
            file.appending().use { it.writeString(" and ash") }

            file.readText() shouldBe "lava and ash"
        } finally {
            SystemFileSystem.delete(file, mustExist = false)
        }
    }
}

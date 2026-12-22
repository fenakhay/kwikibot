package com.fenakhay.kwikibot.scripting

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test

/** Compiled scripts kept between runs, and where. */
class ScriptCacheTest {

    private val directory: File = Files.createTempDirectory("kwikibot-cache").toFile()
    private val cache = File(directory, "cache")

    /** Whether files here have POSIX permissions, which those on Windows do not. */
    private val posix = "posix" in directory.toPath().fileSystem.supportedFileAttributeViews()

    private fun script(text: String): File = File(directory, "cached.bot.kts").apply { writeText(text) }

    private fun jars(): List<String> = cache.list().orEmpty().filter { it.endsWith(".jar") }.sorted()

    @Test
    fun `a script is compiled once and again only when its text changes`() {
        val reported = mutableListOf<String>()

        BotScripts.run(listOf(script("println(\"one\")").path), reported::add, cache) shouldBe 0
        val first = jars()
        val jar = File(cache, first.single())
        jar.setLastModified(0)
        BotScripts.run(listOf(script("println(\"one\")").path), reported::add, cache) shouldBe 0
        jars() shouldBe first
        jar.lastModified() shouldBe 0
        BotScripts.run(listOf(script("println(\"two\")").path), reported::add, cache) shouldBe 0

        first.size shouldBe 1
        jars().size shouldBe 2
        reported shouldBe emptyList()
        if (!posix) return
        PosixFilePermissions.toString(Files.getPosixFilePermissions(cache.toPath())) shouldBe "rwx------"
    }

    @Test
    fun `a cache other users can write to is not used`() {
        if (!posix) return
        Files.createDirectory(cache.toPath())
        Files.setPosixFilePermissions(cache.toPath(), PosixFilePermissions.fromString("rwxrwxrwx"))
        val reported = mutableListOf<String>()

        BotScripts.run(listOf(script("println(\"one\")").path), reported::add, cache) shouldBe 0

        jars() shouldBe emptyList()
        reported.joinToString() shouldContain "others can write to"
    }

    @Test
    fun `the cache is the one the environment names or none`() {
        BotScripts.cacheIn(mapOf("KWIKIBOT_SCRIPT_CACHE" to "/x")) shouldBe File("/x")
        BotScripts.cacheIn(mapOf("KWIKIBOT_SCRIPT_CACHE" to "none")) shouldBe null
        BotScripts.cacheIn(mapOf("XDG_CACHE_HOME" to "/c")) shouldBe File("/c/kwikibot/scripts")
        BotScripts.cacheIn(mapOf("LOCALAPPDATA" to "/l")) shouldBe File("/l/kwikibot/scripts")
    }
}

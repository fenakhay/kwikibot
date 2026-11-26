package com.fenakhay.kwikibot.net.cache

import com.fenakhay.kwikibot.net.transport.ApiRequest
import io.kotest.matchers.shouldBe
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path as JavaPath
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a disk cache leaves on a POSIX file system: who may read it, and what it writes through. */
class DiskCacheFilesTest {

    private val root = Files.createTempDirectory("kwikibot-cache").resolve("cache")
    private val request = ApiRequest.of("query", "titles" to "volcano")
    private val answer = buildJsonObject { put("batchcomplete", true) }

    @Test
    fun `the cache's directories and entries are its owner's alone`() = runTest {
        if ("posix" !in FileSystems.getDefault().supportedFileAttributeViews()) return@runTest
        DiskCache(Path(root.toString())).put(request, answer)
        val entry = entries().single()

        mode(root) shouldBe "rwx------"
        mode(entry.parent) shouldBe "rwx------"
        mode(entry) shouldBe "rw-------"
    }

    @Test
    fun `a link left at an entry's path is replaced and not written through`() = runTest {
        val cache = DiskCache(Path(root.toString()))
        cache.put(request, answer)
        val entry = entries().single()
        val elsewhere = Files.writeString(Files.createTempFile("kwikibot-victim", ".txt"), "kept")
        Files.delete(entry)
        Files.createSymbolicLink(entry, elsewhere)

        cache.put(request, answer)

        Files.readString(elsewhere) shouldBe "kept"
        Files.isSymbolicLink(entry) shouldBe false
        Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS) shouldBe true
    }

    private fun entries(): List<JavaPath> =
        Files.walk(root).use { paths -> paths.filter { it.toString().endsWith(".json") }.toList() }

    private fun mode(path: JavaPath): String =
        PosixFilePermissions.toString(Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS))
}

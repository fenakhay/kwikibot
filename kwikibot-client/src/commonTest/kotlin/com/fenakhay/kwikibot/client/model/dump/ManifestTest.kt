package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.temporaryDirectory
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.io.buffered
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** A manifest as another hand may have left it: entries short of a field, and sums that are not sums. */
class ManifestTest {

    @Test
    fun `a file with no sum a sum of nothing or a sum of no known kind is left out`() {
        val directory = temporaryDirectory("manifest")
        val sum = "a".repeat(64)
        SystemFileSystem.sink(Manifest.pathIn(directory)).buffered().use {
            it.writeString(
                """{"sets": {"current": {"files": {
                   "w-p1p1.xml": {"size": 1},
                   "w-p2p2.xml": {"checksum": null},
                   "w-p3p3.xml": {"checksum": "md5:abc"},
                   "w-p4p4.xml": {"checksum": "sha256:$sum", "verifiedAt": null},
                   "w-p5p5.xml": {"checksum": "sha1:${"b".repeat(40)}"}},
                   "source": null}}}"""
            )
        }

        val entry = Manifest.read(directory).sets.getValue("current")

        entry.files.map { it.name } shouldBe listOf("w-p4p4.xml", "w-p5p5.xml")
        entry.files.map { it.sha256 } shouldBe listOf(sum, null)
        entry.source shouldBe ""
        entry.fetchedAt shouldBe ""
        entry.verifiedAt shouldBe emptyMap()
    }

    @Test
    fun `a field that holds an object or a list is read as missing`() {
        val directory = temporaryDirectory("manifest")
        val sum = "a".repeat(64)
        SystemFileSystem.sink(Manifest.pathIn(directory)).buffered().use {
            it.writeString(
                """{"sets": {"current": {"files": {
                   "w-p1p1.xml": {"checksum": {"sha256": "$sum"}},
                   "w-p2p2.xml": {"checksum": ["sha256:$sum"]},
                   "w-p3p3.xml": {"checksum": "sha256:$sum", "size": {"bytes": 1}, "verifiedAt": [1]}},
                   "source": {"url": "x"}, "fetchedAt": []}}}"""
            )
        }

        val entry = Manifest.read(directory).sets.getValue("current")

        entry.files.map { it.name } shouldBe listOf("w-p3p3.xml")
        entry.files.single().size shouldBe null
        entry.source shouldBe ""
        entry.fetchedAt shouldBe ""
        entry.verifiedAt shouldBe emptyMap()
    }
}

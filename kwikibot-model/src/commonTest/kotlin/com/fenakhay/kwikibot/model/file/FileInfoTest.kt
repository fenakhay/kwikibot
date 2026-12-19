package com.fenakhay.kwikibot.model.file

import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class FileInfoTest {

    private val url = "https://upload.wikimedia.org/wikipedia/commons/a/a1/Volcano.jpg"

    @Test
    fun `a file has dimensions only when it is both wide and tall`() {
        FileInfo(url, width = 800, height = 600).hasDimensions shouldBe true
        FileInfo(url, width = 800).hasDimensions shouldBe false
        FileInfo(url, height = 600).hasDimensions shouldBe false
    }

    @Test
    fun `an upload is only a duplicate when every warning says so`() {
        UploadOutcome.Warned(mapOf("duplicate" to "Volcano.jpg"), "key").isDuplicateOnly shouldBe true
        UploadOutcome.Warned(mapOf("duplicate" to "a", "badfilename" to "b"), "key").isDuplicateOnly shouldBe
            false
        UploadOutcome.Warned(emptyMap(), "key").isDuplicateOnly shouldBe false
    }

    @Test
    fun `an upload that went through carries the title the file got and one refused the wiki's code`() {
        val title = Title.Local(Namespace.FILE, "Volcano.jpg")

        UploadOutcome.Uploaded(title, FileInfo(url)).title shouldBe title
        UploadOutcome.Uploaded(title, null).info shouldBe null
        UploadOutcome.Refused("verification-error", "not an image").code shouldBe "verification-error"
        UploadOutcome.Refused("verification-error", "not an image").detail shouldBe "not an image"
    }

    @Test
    fun `a use of a file on another wiki has an address only when the wiki gave one`() {
        val use = GlobalUsage("fr.wikipedia.org", "Volcan")

        use.wiki shouldBe "fr.wikipedia.org"
        use.title shouldBe "Volcan"
        use.url shouldBe null
    }
}

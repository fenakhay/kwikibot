package com.fenakhay.kwikibot.client.model

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Instant

/** Code compiled against kwikibot 1.4 still finds `DumpPage`'s constructor and `copy` as they were. */
class DumpPageCompatibilityTest {

    private val oldParameters =
        arrayOf(
            String::class.java,
            Int::class.javaPrimitiveType,
            Long::class.javaPrimitiveType,
            Long::class.javaPrimitiveType,
            String::class.java,
            Instant::class.java,
            String::class.java,
            String::class.java,
            Boolean::class.javaPrimitiveType,
            String::class.java,
        )

    @Test
    fun `the constructor and copy of 1_4 are still there and give the new fields their defaults`() {
        val made =
            DumpPage::class
                .java
                .getConstructor(*oldParameters)
                .newInstance("A", 0, 1L, 2L, "text", null, "U", "c", false, null)

        made shouldBe DumpPage("A", 0, 1L, 2L, "text", contributor = "U", comment = "c")

        val withModel = made.copy(model = "wikitext", isMinor = true)
        val copied =
            DumpPage::class
                .java
                .getMethod("copy", *oldParameters)
                .invoke(withModel, "B", 0, 1L, 2L, "text", null, "U", "c", false, null) as DumpPage

        copied.title shouldBe "B"
        copied.model shouldBe "wikitext"
        copied.isMinor shouldBe true
    }

    @Test
    fun `the copy of 1_4 called with some arguments left out keeps the page's own values for them`() {
        val page = DumpPage("A", 0, 1L, 2L, "text", contributor = "U", comment = "c").copy(model = "wikitext")
        val titleOnly = 0b1111111110
        val everyArgument = 0b1111111111
        val copy =
            DumpPage::class
                .java
                .getMethod(
                    "copy\$default",
                    DumpPage::class.java,
                    *oldParameters,
                    Int::class.javaPrimitiveType,
                    Any::class.java,
                )

        val copied =
            copy.invoke(null, page, "B", 0, 0L, 0L, null, null, null, null, false, null, titleOnly, null)
                as DumpPage

        copied shouldBe page.copy(title = "B")
        copy.invoke(
            null,
            page,
            null,
            0,
            0L,
            0L,
            null,
            null,
            null,
            null,
            false,
            null,
            everyArgument,
            null,
        ) shouldBe page
    }
}

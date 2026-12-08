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
}

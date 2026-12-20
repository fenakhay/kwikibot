package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Finding where a tag ends inside the bytes of one page. */
class TagScanTest {

    @Test
    fun `a tag ends at its first greater-than sign`() {
        indexOfGreater("<a b=\"1\">x>".encodeToByteArray(), 0, 11) shouldBe 8
    }

    @Test
    fun `a tag that runs on past the page is a dump cut short`() {
        val thrown =
            assertFailsWith<DumpFormatException> { indexOfGreater("<a b>".encodeToByteArray(), 0, 4) }

        thrown.code shouldBe DumpFormatException.Code.UNEXPECTED_EOF
        thrown.message shouldBe "the dump ends inside a tag"
    }
}

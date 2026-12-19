package com.fenakhay.kwikibot.wikitext

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

class WikitextTest {

    @Test
    fun `a page written back as it was passes the check`() {
        Wikitext.checkWritten("a {{b}}", "a {{b}}")
        Wikitext.checkWritten("", "")
    }

    @Test
    fun `a page written back differently fails at the first character that changed`() {
        val error =
            assertFailsWith<WikitextRoundTripException> { Wikitext.checkWritten("a {{b}}", "a {{c}}") }

        error.offset shouldBe 4
        error.message.orEmpty() shouldContain "would not write back as it was, from 4"
    }

    @Test
    fun `a page written back shorter or longer fails where the shorter text ends`() {
        assertFailsWith<WikitextRoundTripException> { Wikitext.checkWritten("a {{b", "a {{b}}") }
            .offset shouldBe 5
        assertFailsWith<WikitextRoundTripException> { Wikitext.checkWritten("a {{b}} c", "a {{b}}") }
            .offset shouldBe 7
        assertFailsWith<WikitextRoundTripException> { Wikitext.checkWritten("", "a") }.offset shouldBe 0
    }
}

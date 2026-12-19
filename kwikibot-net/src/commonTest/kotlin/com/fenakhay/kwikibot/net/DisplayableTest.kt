package com.fenakhay.kwikibot.net

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** What text from elsewhere looks like once it is safe to show on a terminal. */
class DisplayableTest {

    @Test
    fun `control characters and line separators are written as visible escapes`() {
        displayable("a\u001B]0;owned\u0007b\rc\nd\u0085e f\u007F") shouldBe
            "a\\u001B]0;owned\\u0007b\\u000Dc\\u000Ad\\u0085e\\u2028f\\u007F"
    }

    @Test
    fun `multiline text keeps its line breaks and tabs but not a carriage return`() {
        displayable("a\n\tb\r\u001B[2J", multiline = true) shouldBe "a\n\tb\\u000D\\u001B[2J"
    }

    @Test
    fun `text with nothing to escape is returned as it is`() {
        val text = "Volcano – ヴォルケーノ 🌋"

        displayable(text) shouldBe text
    }

    @Test
    fun `a paragraph separator is escaped as a line separator is`() {
        displayable("a\u2029b") shouldBe "a\\u2029b"
        displayable("a\u2028b", multiline = true) shouldBe "a\\u2028b"
    }
}

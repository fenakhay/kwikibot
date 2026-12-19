package com.fenakhay.kwikibot.wikitext.internal

import com.fenakhay.kwikibot.wikitext.ParseOptions
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ScannerTest {

    private fun scanner(text: String): Scanner {
        val preprocessor = Preprocessor(text, ParseOptions.DEFAULT).apply { run(0, text.length) }
        return Scanner(text, preprocessor, ParseOptions.DEFAULT)
    }

    @Test
    fun `a bare link starts at an absolute scheme at the start of a word`() {
        scanner("http://e.org.").freeLinkEnd(0, 13) shouldBe 12
        scanner("//e.org").freeLinkEnd(0, 7) shouldBe -1
        scanner("xhttp://e.org").freeLinkEnd(1, 13) shouldBe -1
        scanner("http://").freeLinkEnd(0, 7) shouldBe -1
        scanner("e.org").freeLinkEnd(0, 5) shouldBe -1
    }

    @Test
    fun `every char is a word character exactly when it is a letter or a digit or an underscore`() {
        val disagreeing =
            (Char.MIN_VALUE..Char.MAX_VALUE).filter { char ->
                Scanner.isWordChar(char) != (char.isLetterOrDigit() || char == '_')
            }

        disagreeing.shouldBeEmpty()
    }
}

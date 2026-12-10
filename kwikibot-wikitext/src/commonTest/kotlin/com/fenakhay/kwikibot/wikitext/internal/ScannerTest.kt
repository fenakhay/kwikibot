package com.fenakhay.kwikibot.wikitext.internal

import io.kotest.matchers.collections.shouldBeEmpty
import kotlin.test.Test

class ScannerTest {

    @Test
    fun `every char is a word character exactly when it is a letter or a digit or an underscore`() {
        val disagreeing =
            (Char.MIN_VALUE..Char.MAX_VALUE).filter { char ->
                Scanner.isWordChar(char) != (char.isLetterOrDigit() || char == '_')
            }

        disagreeing.shouldBeEmpty()
    }
}

package com.fenakhay.kwikibot.cli

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The text an error is reported by. */
class MessageOfTest {

    @Test
    fun `an error is reported by its message or by its name when it has none`() {
        messageOf(IllegalStateException("the cache is locked")) shouldBe "the cache is locked"
        messageOf(IllegalStateException()) shouldBe IllegalStateException().toString()
    }
}

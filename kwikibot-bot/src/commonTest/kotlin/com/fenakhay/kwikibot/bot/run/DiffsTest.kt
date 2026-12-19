package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.fix.Diffs
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class DiffsTest {

    @Test
    fun `a diff shows the changed lines with context`() {
        val before = "==English==\n\n===Noun===\ntext\n"
        val after = "==English==\n\n===Noun===\ntext\n\n====Derived terms====\n"

        val diff = Diffs.unified(before, after, "volcano")

        diff shouldContain "--- old/volcano"
        diff shouldContain "+++ new/volcano"
        diff shouldContain "+====Derived terms===="
    }

    @Test
    fun `identical text produces no diff`() {
        Diffs.unified("same", "same", "volcano") shouldBe ""
    }

    @Test
    fun `adding a trailing newline is not reported as a rewritten last line`() {
        val diff = Diffs.unified("text", "text\n", "volcano")

        diff.lines().none { it.startsWith("-text") && it.contains("+text") } shouldBe true
    }
}

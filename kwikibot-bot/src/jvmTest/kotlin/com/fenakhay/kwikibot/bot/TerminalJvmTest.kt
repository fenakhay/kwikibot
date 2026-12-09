package com.fenakhay.kwikibot.bot

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** What the JDK and `stty` say of the terminal a run is drawn on. */
class TerminalJvmTest {

    @Test
    fun `the columns are the second figure stty gives and nothing else counts as a width`() {
        columnsFrom("24 80\n") shouldBe 80
        columnsFrom("").shouldBeNull()
        columnsFrom("24").shouldBeNull()
        columnsFrom("24 wide").shouldBeNull()
        columnsFrom("24 0").shouldBeNull()
    }

    @Test
    fun `a test run has no terminal and its width is a real one or none`() {
        standardErrorIsTerminal() shouldBe false
        val columns = terminalColumns()
        (columns == null || columns > 0) shouldBe true
        val windows = System.getProperty("os.name").startsWith("Windows")
        terminalDrawsUnicode() shouldBe (!windows || System.getenv("WT_SESSION") != null)
    }
}

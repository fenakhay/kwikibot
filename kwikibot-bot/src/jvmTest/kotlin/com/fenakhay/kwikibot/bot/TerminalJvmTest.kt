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
    fun `on Windows the columns are the second figure mode con gives in any language`() {
        val english =
            "\nStatus for device CON:\n----------------------\n    Lines:          9001\n" +
                "    Columns:        120\n    Keyboard rate:  31\n"
        val french =
            "\nÉtat du périphérique CON:\n----------\n    Lignes :        30\n    Colonnes :      80\n"

        columnsFromModeCon(english) shouldBe 120
        columnsFromModeCon(french) shouldBe 80
        columnsFromModeCon("Lines: 30").shouldBeNull()
        columnsFromModeCon("").shouldBeNull()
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

package com.fenakhay.kwikibot.bot

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.io.Console
import java.io.IOException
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

    @Test
    fun `a console is a terminal when it says so, or when its JDK cannot say, and no console is none`() {
        isTerminal(Answering(true), Answering::class.java) shouldBe true
        isTerminal(Answering(false), Answering::class.java) shouldBe false
        isTerminal(Any(), Any::class.java) shouldBe true
        isTerminal(null, Console::class.java) shouldBe false
    }

    @Test
    fun `the width is asked of stty, or of mode con on Windows, and is none when neither answers`() {
        val asked = mutableListOf<List<String>>()

        columnsAsked(windows = false) {
            asked += it
            "24 80\n"
        } shouldBe 80
        columnsAsked(windows = true) {
            asked += it
            "Lines: 30\nColumns: 120\n"
        } shouldBe 120
        columnsAsked(windows = false) { throw IOException("no terminal") }.shouldBeNull()

        asked shouldBe listOf(listOf("sh", "-c", "stty size < /dev/tty"), listOf("cmd", "/c", "mode con"))
    }

    @Test
    fun `a second figure of nothing or too large for a width is no width`() {
        columnsFromModeCon("Lines: 30\nColumns: 0\n").shouldBeNull()
        columnsFromModeCon("Lines: 30\nColumns: 99999999999\n").shouldBeNull()
    }

    @Test
    fun `a console on Windows draws blocks only inside Windows Terminal and every other terminal does`() {
        drawsUnicode(windows = false, session = null) shouldBe true
        drawsUnicode(windows = true, session = null) shouldBe false
        drawsUnicode(windows = true, session = "a1b2") shouldBe true
        isWindows("Windows 11") shouldBe true
        isWindows("Mac OS X") shouldBe false
    }

    /** A console of a JDK that can say whether it is a terminal, which answers [answer]. */
    class Answering(private val answer: Boolean) {
        /** What the JDK's `Console.isTerminal` says. */
        fun isTerminal(): Boolean = answer
    }
}

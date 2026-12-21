package com.fenakhay.kwikibot.bot.run

import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test

/** What is printed to `System.err` while a progress line is drawn goes above it, a whole line at a time. */
class OutputGuardTest {

    @Test
    fun `lines written to standard error go through the display and the stream is put back after`() {
        val before = System.err
        val written = ByteArrayOutputStream()
        val stream = PrintStream(written, true)
        System.setErr(stream)
        val calls = mutableListOf<String>()
        try {
            val undo = guardOutput { write ->
                calls += "clear"
                write()
                calls += "draw"
            }
            System.err.print("a part")
            calls shouldBe emptyList()
            System.err.println(" of a line")
            System.err.println("another")
            undo()

            calls shouldBe listOf("clear", "draw", "clear", "draw")
            val newline = System.lineSeparator()
            written.toString() shouldBe "a part of a line${newline}another$newline"
            System.err shouldBe stream
        } finally {
            System.setErr(before)
        }
    }

    @Test
    fun `a part line still held when the display ends is written as it is`() {
        val before = System.err
        val written = ByteArrayOutputStream()
        System.setErr(PrintStream(written, true))
        try {
            val undo = guardOutput { it() }
            System.err.print("unfinished")
            undo()

            written.toString() shouldBe "unfinished"
        } finally {
            System.setErr(before)
        }
    }
}

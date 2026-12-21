package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlinx.io.Buffer
import kotlinx.io.readString

/** What is printed to `System.err` while a progress line is drawn, and after the line stepped aside. */
class ProgressOutputJvmTest {

    private fun ref(title: String) = PageRef(WikiId("testwiki"), Title.Local(Namespace.MAIN, title))

    /** Runs [block] with `System.err` writing to a buffer, and gives what was written there. */
    private fun capturingStandardError(block: () -> Unit): String {
        val before = System.err
        val written = ByteArrayOutputStream()
        System.setErr(PrintStream(written, true))
        try {
            block()
        } finally {
            System.setErr(before)
        }
        return written.toString()
    }

    @Test
    fun `a line printed while the progress is drawn clears it first and draws it again below`() {
        val drawn = Buffer()
        val printed = capturingStandardError {
            val progress = Progress(total = 2, sink = drawn, width = 200)
            progress.record(PageOutcome.Unchanged(ref("a")))
            drawn.clear()

            System.err.println("a log line")
            progress.finish()
        }

        printed shouldBe "a log line${System.lineSeparator()}"
        drawn.readString() shouldStartWith "\r\u001B[K\r"
    }

    @Test
    fun `a line printed through the progress after it stepped aside is written as it is`() {
        val drawn = Buffer()
        val printed = capturingStandardError {
            val automatic = Progress(total = 2, sink = drawn, width = 200).also { it.automatic = true }
            val own = Progress(total = 2, sink = Buffer(), width = 200, enabled = false)
            val outcome = PageOutcome.Unchanged(ref("a"))
            automatic.record(outcome)
            val guarded = System.err
            own.record(outcome)
            automatic.stepAsideIfBotRecorded(outcome)
            drawn.clear()

            guarded.println("late")
        }

        printed shouldBe "late${System.lineSeparator()}"
        drawn.size shouldBe 0L
    }

    @Test
    fun `a line written a byte at a time goes above the progress once it ends`() {
        val calls = mutableListOf<String>()
        val printed = capturingStandardError {
            val undo = guardOutput { write ->
                calls += "above"
                write()
            }
            "ok\n".forEach { System.err.write(it.code) }
            undo()
        }

        printed shouldBe "ok\n"
        calls shouldBe listOf("above")
    }
}

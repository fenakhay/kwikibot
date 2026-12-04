package com.fenakhay.kwikibot.scripting

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import kotlin.test.Test

/** What the shell shows for what is typed into it. */
class ShellTest {

    /** What the lines run against. */
    class Receiver {
        val greeting: String = "hello"

        val hostile: String = "red\u001b[31mtext"
    }

    private fun session(vararg lines: String): String {
        val typed = ArrayDeque(lines.toList())
        val shown = StringBuilder()
        ReplEngine(Receiver(), IMPORTS).use { engine ->
            Shell(engine::eval, { typed.removeFirstOrNull() }, { shown.append(it) }).run()
        }
        return shown.toString()
    }

    @Test
    fun `values are shown with their type and later lines see earlier ones`() {
        val shown = session("val n = 2", "n * 21", "listOf(\"a\", \"b\")", "greeting")

        shown shouldContain ": Int = 42"
        shown shouldContain ": List<String> = [a, b]"
        shown shouldContain ": String = \"hello\""
    }

    @Test
    fun `an open brace carries on to the next line and errors leave the shell going`() {
        val shown =
            session(
                "fun twice(x: Int): Int {",
                "    return x * 2",
                "}",
                "twice(4)",
                "val y: Int = \"no\"",
                "error(\"boom\")",
                "twice(5)",
            )

        shown shouldContain Shell.MORE
        shown shouldContain ": Int = 8"
        shown shouldContain "error: line 1:"
        shown shouldContain "error: boom"
        shown shouldContain ": Int = 10"
    }

    @Test
    fun `control characters from a value are escaped and long values cut short`() {
        val shown = session("hostile", "(1..30).toList()", "\"x\".repeat(5000)")

        shown shouldNotContain "\u001b"
        shown shouldContain "\\u001B"
        shown shouldContain ", …] (30)"
        shown shouldContain "(2000 of 5002 characters)"
    }

    @Test
    fun `commands paste load and quit`() {
        val file =
            File(Files.createTempDirectory("kwikibot-shell").toFile(), "load.kts").apply {
                writeText("6 * 7")
            }

        val shown = session(":paste", "val a = 1", "a + 1", "", ":load ${file.path}", ":nope", ":quit", "99")

        shown shouldContain ": Int = 2"
        shown shouldContain ": Int = 42"
        shown shouldContain "unknown command :nope"
        shown shouldNotContain "99"
    }

    @Test
    fun `unfinished entries are told from finished ones`() {
        Unfinished.check("listOf(1,") shouldBe true
        Unfinished.check("\"\"\"raw") shouldBe true
        Unfinished.check("/* note") shouldBe true
        Unfinished.check("\"(\" + ')'") shouldBe false
        Unfinished.check("f(1) // (") shouldBe false
        Shell.shortType(
            "kotlin.collections.Map<kotlin.String, com.fenakhay.kwikibot.model.page.PageRef>"
        ) shouldBe "Map<String, PageRef>"
    }
}

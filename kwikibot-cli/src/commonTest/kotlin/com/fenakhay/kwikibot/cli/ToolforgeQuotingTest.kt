package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

class ToolforgeQuotingTest {

    private val awkward =
        listOf(
            "key: value",
            "# not a comment",
            "it's",
            "say \"hi\"",
            "two words",
            "\$HOME",
            "line one\nline two",
            "back\\slash",
            "",
            "tab\there",
            "-",
            "@daily",
            "a=b",
            "~",
            "*",
            "semi;colon",
            "pipe|amp&",
            "`tick`",
            "bell\u0007del\u007Fnel\u0085ls\u2028ps\u2029nc\uFFFE",
            "Ångström λ 日本",
        )

    @Test
    fun `plainly safe words are left as they are`() {
        listOf(
                "java",
                "-jar",
                "bots/mybot.jar",
                "--save",
                "cat:English",
                "-Xss1m",
                "a,b",
                "user@host",
                "50%",
                "+1",
            )
            .forEach { shellWord(it) shouldBe it }
    }

    @Test
    fun `every other word is single-quoted with its own single quotes escaped`() {
        shellWord("") shouldBe "''"
        shellWord("two words") shouldBe "'two words'"
        shellWord("\$HOME") shouldBe "'\$HOME'"
        shellWord("a=b") shouldBe "'a=b'"
        shellWord("it's") shouldBe "'it'\\''s'"
        shellWord("''") shouldBe "''\\'''\\'''"
        shellWord("line one\nline two") shouldBe "'line one\nline two'"
    }

    @Test
    fun `YAML strings are double-quoted with what YAML would misread escaped`() {
        yamlString("plain") shouldBe "\"plain\""
        yamlString("") shouldBe "\"\""
        yamlString("key: value # note") shouldBe "\"key: value # note\""
        yamlString("say \"hi\" \\o/") shouldBe "\"say \\\"hi\\\" \\\\o/\""
        yamlString("a\nb\rc\td") shouldBe "\"a\\nb\\rc\\td\""
        yamlString("\u0000\u001F\u007F\u0085\u009F") shouldBe "\"\\u0000\\u001f\\u007f\\u0085\\u009f\""
        yamlString("\u2028\u2029\uFFFE\uFFFF") shouldBe "\"\\u2028\\u2029\\ufffe\\uffff\""
        yamlString(" \u00A0Ångström\uFEFF日本 ") shouldBe "\" \u00A0Ångström\uFEFF日本 \""
    }

    @Test
    fun `awkward arguments and paths come back word for word`() = runTest {
        val out = Path(temporaryDirectory("kwikibot-cli"), "jobs.yaml")
        val jar = "my bots/it's \$here.jar"

        val result =
            kwikibot(CliEnvironment(searchPath = { emptyList() }))
                .test(
                    listOf("toolforge", "init", "--output", "$out", "--name", "awkward", "--jar", jar) +
                        awkward.flatMap { listOf("--args", it) }
                )

        result.statusCode shouldBe 0
        val yaml = SystemFileSystem.source(out).buffered().use { it.readString() }
        val command = yaml.lines().single { it.startsWith("  command: ") }.removePrefix("  command: ")
        val words = splitShell(readYamlString(command))
        words shouldBe listOf("java", "-jar", jar) + awkward
    }

    @Test
    fun `a quoted command reads back as the words it was made of`() {
        val job = ToolforgeJob("j", listOf("java", "-jar", "x.jar") + awkward, JobKind.OneOff)

        splitShell(readYamlString(yamlString(job.commandLine))) shouldBe job.command
    }

    @Test
    fun `the exact line for a jar path and arguments with special characters`() {
        val job =
            ToolforgeJob(
                "j",
                listOf("java", "-jar", "my bot.jar", "a: b", "#c", "it's", "\"q\"", "\$X", "1\n2"),
                JobKind.OneOff,
            )

        job.yaml().lines()[1] shouldBe
            "  command: \"java -jar 'my bot.jar' 'a: b' '#c' 'it'\\\\''s' '\\\"q\\\"' '\$X' '1\\n2'\""
    }
}

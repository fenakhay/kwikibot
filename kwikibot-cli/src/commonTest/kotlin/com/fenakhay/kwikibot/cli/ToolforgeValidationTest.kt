package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.testing.CliktCommandTestResult
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

class ToolforgeValidationTest {

    private val directory = temporaryDirectory("kwikibot-cli")
    private val out = Path(directory, "jobs.yaml")

    private suspend fun init(vararg flags: String): CliktCommandTestResult =
        kwikibot(CliEnvironment(searchPath = { emptyList() }))
            .test(listOf("toolforge", "init", "--output", "$out") + flags)

    private suspend fun refused(vararg flags: String, saying: String) {
        val result = init(*flags)
        withClue(flags.joinToString(" ")) {
            result.statusCode shouldBe 1
            result.stderr shouldContain saying
            SystemFileSystem.exists(out) shouldBe false
        }
    }

    private suspend fun accepted(vararg flags: String) {
        val result = init(*flags, "--force")
        withClue(flags.joinToString(" ") + "\n" + result.stderr) { result.statusCode shouldBe 0 }
    }

    @Test
    fun `a name and a jar are both needed`() = runTest {
        refused("--jar", "mybot.jar", saying = "missing option --name")
        refused("--name", "mybot", saying = "missing option --jar")
        refused("--name", "mybot", "--jar", "", saying = "invalid value for --jar: must not be empty")
    }

    @Test
    fun `a name Toolforge would refuse is refused`() = runTest {
        val message =
            "invalid value for --name: Toolforge takes up to 52 lower-case letters, digits, '-' and '.'"
        listOf(
                "MyBot",
                "my_bot",
                "my bot",
                "-mybot",
                "mybot-",
                "my..bot",
                ".mybot",
                "mybot.",
                "",
                "a".repeat(53),
            )
            .forEach { refused("--name", it, "--jar", "b.jar", saying = message) }
    }

    @Test
    fun `a name Toolforge takes is taken`() = runTest {
        listOf("mybot", "my-bot", "my.bot-2", "7", "a".repeat(52)).forEach {
            accepted("--name", it, "--jar", "b.jar")
        }
    }

    @Test
    fun `a schedule Toolforge would refuse is refused`() = runTest {
        val message =
            "invalid value for --schedule: expected five cron fields or one of " +
                "@hourly, @daily, @weekly, @monthly, @yearly"
        listOf("* * * *", "* * * * * *", "@often", "@reboot", "0\t3 * * *", "0 3 * * ?", "", "daily")
            .forEach {
                refused("--name", "mybot", "--jar", "b.jar", "--schedule", it, saying = message)
            }
    }

    @Test
    fun `a schedule Toolforge takes is taken`() = runTest {
        (SCHEDULE_MACROS + listOf("17 3 * * *", "*/5  * * * mon-fri", "0 0,12 1 jan *")).forEach {
            accepted("--name", "mybot", "--jar", "b.jar", "--schedule", it)
        }
    }

    @Test
    fun `limits that are not quantities are refused`() = runTest {
        listOf("1 Gi", "1GB", "Gi", "-1Gi", "1.Gi", "").forEach {
            refused(
                "--name",
                "m",
                "--jar",
                "b.jar",
                "--mem",
                it,
                saying = "invalid value for --mem: expected a",
            )
        }
        listOf("one", "1 core", "-1", ".5").forEach {
            refused(
                "--name",
                "m",
                "--jar",
                "b.jar",
                "--cpu",
                it,
                saying = "invalid value for --cpu: expected a",
            )
        }
        accepted("--name", "m", "--jar", "b.jar", "--mem", "500Mi", "--cpu", "250m")
        accepted("--name", "m", "--jar", "b.jar", "--mem", "1G", "--cpu", "2")
    }

    @Test
    fun `emails other than the four Toolforge knows are refused`() = runTest {
        refused("--name", "m", "--jar", "b.jar", "--emails", "always", saying = "invalid value for --emails")
        listOf("none", "all", "onfinish", "onfailure").forEach {
            accepted("--name", "m", "--jar", "b.jar", "--emails", it)
        }
    }

    @Test
    fun `an empty state directory is refused`() = runTest {
        refused(
            "--name",
            "m",
            "--jar",
            "b.jar",
            "--state",
            "",
            saying = "invalid value for --state: must not be",
        )
    }

    @Test
    fun `continuous takes no value`() = runTest {
        refused("--name", "m", "--jar", "b.jar", "--continuous=yes", saying = "--continuous")
    }
}

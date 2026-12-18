package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.testing.CliktCommandTestResult
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

class ToolforgeInitTest {

    private val directory = temporaryDirectory("kwikibot-cli")
    private val out = Path(directory, "jobs.yaml")
    private val config = Path(directory, "kwikibot.toml")

    private suspend fun init(vararg flags: String): CliktCommandTestResult =
        kwikibot(CliEnvironment(searchPath = { listOf(config) }))
            .test(listOf("toolforge", "init", "--output", "$out") + flags)

    private fun configure(text: String) {
        config.writeText(text.trimIndent())
    }

    private fun configureLogin() {
        configure(
            """
            [bot]
            name = "MyBot"
            contact = "https://en.wiktionary.org/wiki/User:Operator"

            [login]
            account = "MyBot"
            botName = "task"
            """
        )
    }

    @Test
    fun `a scheduled job runs the jar on the jdk image at its schedule`() = runTest {
        configureLogin()

        val result = init("--name", "mybot", "--jar", "mybot.jar", "--schedule", "@daily", "--args", "--save")

        result.statusCode shouldBe 0
        out.readText() shouldBe
            """
            - name: "mybot"
              command: "java -jar mybot.jar --save"
              image: "jdk21"
              schedule: "@daily"

            """
                .trimIndent()
        result.stdout shouldBe
            """
            wrote $out
            Create the envvars the credentials are read from; each command asks for its value:
              toolforge envvars create KWIKIBOT_PASSWORD
            Then load the job from the tool's home directory:
              toolforge jobs load jobs.yaml

            """
                .trimIndent()
        result.stderr shouldBe ""
    }

    @Test
    fun `a continuous job says so with every limit it is given`() = runTest {
        configureLogin()

        val result =
            init(
                "--name",
                "watcher",
                "--jar",
                "bots/watcher.jar",
                "--continuous",
                "--mem",
                "1Gi",
                "--cpu",
                "0.5",
                "--emails",
                "onfailure",
                "--mount",
                "all",
            )

        result.statusCode shouldBe 0
        out.readText() shouldBe
            """
            - name: "watcher"
              command: "java -jar bots/watcher.jar"
              image: "jdk21"
              continuous: true
              mem: "1Gi"
              cpu: "0.5"
              emails: "onfailure"
              mount: "all"

            """
                .trimIndent()
    }

    @Test
    fun `a job with neither a schedule nor continuous runs once`() = runTest {
        configureLogin()

        val result = init("--name", "once", "--jar", "once.jar", "--emails", "onfinish")

        result.statusCode shouldBe 0
        out.readText() shouldBe
            """
            - name: "once"
              command: "java -jar once.jar"
              image: "jdk21"
              emails: "onfinish"

            """
                .trimIndent()
    }

    @Test
    fun `state adds the state directory and resume before the bot's own arguments`() = runTest {
        configureLogin()

        val result =
            init(
                "--name",
                "mybot",
                "--jar",
                "mybot.jar",
                "--state",
                "state/mybot",
                "--java-option",
                "-XX:MaxRAMPercentage=75",
                "--java-option",
                "-Xss1m",
                "--args",
                "cat:English lemmas",
                "--args",
                "--save",
            )

        result.statusCode shouldBe 0
        out.readText() shouldContain
            "command: \"java '-XX:MaxRAMPercentage=75' -Xss1m -jar mybot.jar --state state/mybot --resume " +
                "'cat:English lemmas' --save\""
    }

    @Test
    fun `an existing file is left alone unless forced`() = runTest {
        configureLogin()
        out.writeText("- name: mine\n")

        val refused = init("--name", "mybot", "--jar", "mybot.jar")

        refused.statusCode shouldBe 1
        refused.stderr shouldBe "$out already exists; pass --force to overwrite it\n"
        out.readText() shouldBe "- name: mine\n"

        val forced = init("--name", "mybot", "--jar", "mybot.jar", "--force")

        forced.statusCode shouldBe 0
        out.readText() shouldBe "- name: \"mybot\"\n  command: \"java -jar mybot.jar\"\n  image: \"jdk21\"\n"
    }

    @Test
    fun `a schedule and continuous together are refused`() = runTest {
        configureLogin()

        val result = init("--name", "mybot", "--jar", "mybot.jar", "--schedule", "@daily", "--continuous")

        result.statusCode shouldBe 1
        result.stderr shouldContain "option --schedule cannot be used with --continuous"
        SystemFileSystem.exists(out) shouldBe false
    }

    @Test
    fun `the job loads from the file's own name in the tool's home directory`() = runTest {
        configureLogin()
        val named = Path(directory, "my bot.yaml")

        val result =
            kwikibot(CliEnvironment(searchPath = { listOf(config) }))
                .test(listOf("toolforge", "init", "--output", "$named", "--name", "mybot", "--jar", "b.jar"))

        result.statusCode shouldBe 0
        result.stdout.lines().last { it.isNotEmpty() } shouldBe "  toolforge jobs load 'my bot.yaml'"
    }

    @Test
    fun `the help says it writes one job and quotes for the shell`() = runTest {
        val help = kwikibot(CliEnvironment(searchPath = { emptyList() })).test("toolforge init --help").stdout

        help shouldContain "Write a jobs.yaml that runs a bot's jar on Toolforge."
        help.replace(Regex("\\s+"), " ") shouldContain "init never adds to an existing jobs.yaml"
        help.replace(Regex("\\s+"), " ") shouldContain
            "/bin/sh, so every word that needs it is in single quotes"
    }

    @Test
    fun `the toolforge command lists init`() = runTest {
        val help = kwikibot(CliEnvironment(searchPath = { emptyList() })).test("toolforge --help").stdout

        help shouldContain "Run a bot on Wikimedia Toolforge."
        help shouldContain Regex("init\\s+Write a jobs.yaml that runs a bot's jar on Toolforge.")
    }

    private fun Path.writeText(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }

    private fun Path.readText(): String = SystemFileSystem.source(this).buffered().use { it.readString() }
}

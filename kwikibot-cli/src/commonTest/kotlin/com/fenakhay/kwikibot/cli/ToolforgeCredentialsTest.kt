package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.BotConfig
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.testing.CliktCommandTestResult
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

class ToolforgeCredentialsTest {

    private val directory = temporaryDirectory("kwikibot-cli")
    private val out = Path(directory, "jobs.yaml")
    private val config = Path(directory, "kwikibot.toml")

    private suspend fun init(
        vararg flags: String,
        search: List<Path> = listOf(config),
    ): CliktCommandTestResult =
        kwikibot(CliEnvironment(searchPath = { search }))
            .test(
                listOf("toolforge", "init", "--output", "$out", "--name", "mybot", "--jar", "b.jar") + flags
            )

    private fun configure(
        sections: String,
        contact: String = "https://en.wiktionary.org/wiki/User:Operator",
    ) {
        SystemFileSystem.sink(config).buffered().use {
            it.writeString("[bot]\nname = \"MyBot\"\ncontact = \"$contact\"\n\n" + sections.trimIndent())
        }
    }

    private fun CliktCommandTestResult.envvars(): List<String> =
        stdout.lines().filter { it.startsWith("  toolforge envvars create ") }

    private fun warning(problem: String): String =
        "warning: $problem, so the bot's User-Agent names no contact of yours, which Wikimedia requires. " +
            "Set [bot] contact in the bot's kwikibot.toml.\n"

    @Test
    fun `every credential variable the configuration names gets an envvar line with no value`() = runTest {
        configure(
            """
            [login]
            account = "MyBot"
            botName = "task"
            passwordEnv = "MYBOT_PASSWORD"

            [oauth]
            tokenEnv = "MYBOT_TOKEN"

            [oauth1]
            """
        )

        val result = init()

        result.statusCode shouldBe 0
        result.envvars() shouldContainExactly
            listOf(
                "  toolforge envvars create MYBOT_PASSWORD",
                "  toolforge envvars create MYBOT_TOKEN",
                "  toolforge envvars create KWIKIBOT_OAUTH_CONSUMER_KEY",
                "  toolforge envvars create KWIKIBOT_OAUTH_CONSUMER_SECRET",
                "  toolforge envvars create KWIKIBOT_OAUTH_ACCESS_TOKEN",
                "  toolforge envvars create KWIKIBOT_OAUTH_ACCESS_SECRET",
            )
        result.stderr shouldBe ""
    }

    @Test
    fun `the secrets themselves are never printed`() = runTest {
        configure("[login]\naccount = \"MyBot\"\nbotName = \"task\"")

        val result =
            kwikibot(CliEnvironment(searchPath = { listOf(config) }))
                .test(
                    listOf("toolforge", "init", "--output", "$out", "--name", "mybot", "--jar", "b.jar"),
                    envvars = mapOf("KWIKIBOT_PASSWORD" to "hunter2"),
                )

        result.statusCode shouldBe 0
        result.output shouldNotContain "hunter2"
        result.envvars() shouldContainExactly listOf("  toolforge envvars create KWIKIBOT_PASSWORD")
    }

    @Test
    fun `an anonymous configuration needs no envvar`() = runTest {
        configure("")

        val result = init()

        result.statusCode shouldBe 0
        result.envvars() shouldBe emptyList()
        result.stdout.lines()[1] shouldBe
            "The configuration names no credentials, so there is no envvar to create."
    }

    @Test
    fun `a name Toolforge would refuse as an envvar is warned about`() = runTest {
        configure(
            """
            [login]
            account = "MyBot"
            botName = "task"
            passwordEnv = "TOOL_PASSWORD"

            [oauth]
            tokenEnv = "TOK"
            optional = true

            [oauth1]
            consumerKeyEnv = "1_KEY"
            consumerSecretEnv = "lower_case"
            accessTokenEnv = "WITH SPACE"
            accessSecretEnv = "GOOD_NAME"
            """
        )

        val result = init()

        result.statusCode shouldBe 0
        result.envvars() shouldContainExactly listOf("  toolforge envvars create GOOD_NAME")
        result.stderr shouldBe
            listOf("TOOL_PASSWORD", "TOK", "1_KEY", "lower_case", "WITH SPACE").joinToString("") {
                "warning: Toolforge refuses \"$it\" as an envvar name: it takes four or more upper-case " +
                    "letters, digits and underscores, not starting with a digit or TOOL_.\n"
            }
    }

    @Test
    fun `a name with a carriage return in it gets no command and shows the return escaped`() = runTest {
        configure(
            """
            [login]
            account = "MyBot"
            botName = "task"
            passwordEnv = "X\r  toolforge envvars create Y; id #"
            """
        )

        val result = init()

        result.statusCode shouldBe 0
        result.stdout shouldNotContain "\r"
        result.envvars().shouldBeEmpty()
        result.stderr shouldContain "\"X\\r  toolforge envvars create Y; id #\""
    }

    @Test
    fun `with no configuration the template's variable is named and the missing contact warned about`() =
        runTest {
            val result = init(search = emptyList())

            result.statusCode shouldBe 0
            result.envvars() shouldContainExactly listOf("  toolforge envvars create KWIKIBOT_PASSWORD")
            result.stderr shouldBe warning("no kwikibot.toml was found")
        }

    @Test
    fun `the template's own contact is warned about`() = runTest {
        SystemFileSystem.sink(config).buffered().use { it.writeString(BotConfig.template()) }

        val result = init()

        result.statusCode shouldBe 0
        result.stderr shouldBe warning("[bot] contact is the one init-config writes")
    }

    @Test
    fun `an empty contact is warned about`() = runTest {
        configure("", contact = " ")

        init().stderr shouldBe warning("[bot] contact is empty")
    }

    @Test
    fun `config names the configuration to read`() = runTest {
        val elsewhere = Path(directory, "elsewhere.toml")
        configure("[login]\naccount = \"MyBot\"\nbotName = \"task\"\npasswordEnv = \"ELSEWHERE_PASSWORD\"")
        SystemFileSystem.atomicMove(config, elsewhere)

        val result = init("--config", "$elsewhere", search = emptyList())

        result.statusCode shouldBe 0
        result.envvars() shouldContainExactly listOf("  toolforge envvars create ELSEWHERE_PASSWORD")
        result.stderr shouldBe ""
    }

    @Test
    fun `a configuration that is not there stops it before anything is written`() = runTest {
        val result = init("--config", "${Path(directory, "absent.toml")}")

        result.statusCode shouldBe 1
        result.stderr shouldBe "no configuration at ${Path(directory, "absent.toml")}\n"
        SystemFileSystem.exists(out) shouldBe false
    }
}

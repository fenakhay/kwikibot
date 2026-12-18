package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.net.Kwikibot
import com.github.ajalt.clikt.command.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

class KwikibotTest {

    private val environment = CliEnvironment(searchPath = { emptyList() })

    @Test
    fun `the help names every command and what it does`() = runTest {
        val result = kwikibot(environment).test("--help")

        result.statusCode shouldBe 0
        result.stdout.lines()[2].trim() shouldBe "Talk to a MediaWiki wiki."
        val commands =
            result.stdout
                .substringAfter("Commands:\n")
                .lines()
                .filter { it.isNotBlank() }
                .associate { it.trim().substringBefore(' ') to it.trim().substringAfter(' ').trim() }
        commands shouldBe
            mapOf(
                "whoami" to "Show the account the wiki sees.",
                "get" to "Print the wikitext of a page.",
                "login" to "Log in and report the result.",
                "init-config" to "Write a starter kwikibot.toml.",
                "config" to "Show the configuration in effect.",
                "detect" to "Find the api.php of the wiki at a URL.",
                "version" to "Show the library and runtime versions.",
                "toolforge" to "Run a bot on Wikimedia Toolforge.",
                "dump" to "Download Wikimedia's dumps and keep them on disk.",
                "run" to "Run a bot script, a .bot.kts file.",
                "shell" to "Run Kotlin a line at a time against the wiki.",
                "undo-run" to "Undo the edits a run saved, from its --state directory.",
                "compare-render" to "Show how pages render with changed templates and modules.",
                "wikt" to "Look up Wiktionary's languages, entries and term pages.",
                "init-script" to "Write a starter bot script to run with kwikibot run.",
                "scripts" to "List the bot scripts kwikibot run knows by name.",
                "completion" to "Print the tab-completion script for bash, zsh or fish.",
            )
    }

    @Test
    fun `completion prints a script for each shell that knows every command`() = runTest {
        for (shell in listOf("bash", "zsh", "fish")) {
            val result = kwikibot(environment).test("completion $shell")

            result.statusCode shouldBe 0
            for (command in listOf("whoami", "get", "toolforge", "completion")) {
                result.stdout shouldContain command
            }
        }
    }

    @Test
    fun `completion refuses a shell it cannot write for`() = runTest {
        val result = kwikibot(environment).test("completion powershell")

        result.statusCode shouldBe 1
        result.stderr shouldContain "powershell"
    }

    @Test
    fun `version reports the library and what it runs on`() = runTest {
        val result = kwikibot(environment).test("version")

        result.statusCode shouldBe 0
        result.stdout shouldBe Kwikibot.report()
    }

    @Test
    fun `the machine's configuration is looked for where the library looks`() {
        CliEnvironment.SYSTEM.searchPath() shouldBe BotConfig.searchPath()
    }
}

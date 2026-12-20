package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.net.Kwikibot
import com.github.ajalt.clikt.command.test
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/** What `kwikibot run` hands the `kotlin` tool, and what `kwikibot init-script` writes. */
class ScriptsTest {

    private val directory = temporaryDirectory("kwikibot-scripts")
    private val script = Path(directory, "hello.bot.kts").also { it.writeText("bot { 0 }") }
    private val commands = mutableListOf<List<String>>()

    private suspend fun kwikibot(
        vararg argv: String,
        status: Int = 0,
        envvars: Map<String, String> = emptyMap(),
        configs: List<Path> = emptyList(),
        workingDirectory: Path = Path(BotConfig.FILE_NAME),
    ) =
        kwikibot(
                CliEnvironment(
                    searchPath = { configs },
                    workingDirectoryFile = workingDirectory,
                    processes = { command ->
                        commands += command
                        status
                    },
                )
            )
            .test(argv.toList(), envvars = envvars)

    @Test
    fun `run hands kotlin a script that fetches this version and the bot script with its arguments`() =
        runTest {
            val result = kwikibot("run", "$script", "--save", "--limit", "5", "extra")

            result.statusCode shouldBe 0
            val command = commands.single()
            command[0] shouldBe "kotlin"
            command.drop(2) shouldBe listOf("$script", "--save", "--limit", "5", "extra")
            val bootstrap = Path(command[1]).readText()
            bootstrap shouldContain
                "@file:DependsOn(\"com.fenakhay.kwikibot:kwikibot-scripting:${Kwikibot.version}\")"
            bootstrap shouldContain "com.fenakhay.kwikibot.scripting.BotScripts.main(args)"
        }

    @Test
    fun `run takes the kotlin tool the version and the repositories it is told to`() = runTest {
        kwikibot("run", "--scripting-version", "9.9.9", "--repository", "file:///tmp/m\"2", "$script")
        kwikibot("run", "$script", envvars = mapOf("KOTLIN_HOME" to "/opt/kotlin"))
        kwikibot("run", "--kotlin", "/usr/local/bin/kotlin", "$script")

        val bootstrap = Path(commands[0][1]).readText()
        bootstrap shouldContain "@file:Repository(\"file:///tmp/m\\\"2\")"
        bootstrap shouldContain "kwikibot-scripting:9.9.9"
        commands.map { it[0] } shouldBe listOf("kotlin", "/opt/kotlin/bin/kotlin", "/usr/local/bin/kotlin")
    }

    @Test
    fun `a script that fails passes its status on and a missing one runs nothing`() = runTest {
        kwikibot("run", "$script", status = 3).statusCode shouldBe 3
        commands.clear()

        val missing = kwikibot("run", "${Path(directory, "absent.bot.kts")}")

        missing.statusCode shouldBe 1
        missing.stderr shouldContain "no script at"
        commands.shouldBeEmpty()
    }

    @Test
    fun `init-script writes the starter and leaves a file that is there alone unless forced`() = runTest {
        val out = Path(directory, "bot.bot.kts")

        kwikibot("init-script", "--out", "$out").statusCode shouldBe 0
        out.readText() shouldBe SCRIPT_STARTER
        out.writeText("// mine")
        kwikibot("init-script", "--out", "$out").statusCode shouldBe 1
        out.readText() shouldBe "// mine"
        kwikibot("init-script", "--out", "$out", "--force").statusCode shouldBe 0
        out.readText() shouldBe SCRIPT_STARTER
    }

    @Test
    fun `run takes a name that is not a file as a bundled script and passes its arguments on`() = runTest {
        val result = kwikibot("run", "replace", "--from", "teh", "--to", "the", "cat:Typos")

        result.statusCode shouldBe 0
        val command = commands.single()
        command.drop(3) shouldBe listOf("--from", "teh", "--to", "the", "cat:Typos")
        command[2] shouldEndWith "-replace.bot.kts"
        Path(command[2]).readText() shouldBe bundledScript("replace")?.text
    }

    @Test
    fun `shell hands kotlin a script that starts the shell of this version with the flags`() = runTest {
        val result = kwikibot("shell", "--save", "--anonymous", "--limit", "3")

        result.statusCode shouldBe 0
        val command = commands.single()
        command[0] shouldBe "kotlin"
        command.drop(2) shouldBe listOf("--save", "--anonymous", "--limit", "3")
        val bootstrap = Path(command[1]).readText()
        bootstrap shouldContain "kwikibot-scripting:${Kwikibot.version}"
        bootstrap shouldContain "com.fenakhay.kwikibot.scripting.BotShell.main(args)"
    }

    @Test
    fun `run refuses a name that is neither a file nor a bundled script`() = runTest {
        val result = kwikibot("run", "no-such-script")

        result.statusCode shouldBe 1
        result.stderr shouldContain "no bundled script of that name"
        commands.shouldBeEmpty()
    }

    @Test
    fun `scripts lists every bundled script with what it does`() = runTest {
        val result = kwikibot("scripts")

        result.statusCode shouldBe 0
        for (script in BUNDLED_SCRIPTS) {
            result.stdout shouldContain Regex("(?m)^${script.name} +${Regex.escape(script.summary)}$")
        }
        BUNDLED_SCRIPTS.map { it.name } shouldContainAll
            listOf("replace", "category", "template", "redirects", "addtext", "wiktionary-layout")
        BUNDLED_SCRIPTS.map { it.name } shouldContainAll listOf("touch", "unlink", "cosmetic", "listpages")
        BUNDLED_SCRIPTS.map { it.name } shouldContainAll
            listOf("movepages", "delete", "undelete", "protect", "upload", "noreferences")
        BUNDLED_SCRIPTS.map { it.name } shouldContainAll listOf("templatecount", "pagestats")
    }

    @Test
    fun `the scripts that change pages save only with --save and those that read never log in`() {
        for (name in listOf("movepages", "delete", "undelete", "protect", "upload")) {
            val text = bundledScript(name)?.text.orEmpty()
            text shouldContain "bot {"
            text shouldContain "act("
            text shouldContain "without --save"
        }
        bundledScript("noreferences")?.text.orEmpty() shouldContain "sweep(given.sources())"
        bundledScript("replace")?.text.orEmpty() shouldContain "config.fix(name)"
        for (name in listOf("templatecount", "pagestats")) {
            val text = bundledScript(name)?.text.orEmpty()
            text shouldContain "bot(anonymous = true) {"
            text shouldNotContain Regex("act\\(|sweep\\(|\\.edit\\(|\\.move\\(|\\.delete\\(|\\.protect\\(")
        }
    }

    @Test
    fun `run puts the defaults kwikibot toml gives a bundled script before its own arguments`() = runTest {
        val config = Path(directory, "kwikibot.toml")
        config.writeText(
            "[bot]\nname = \"B\"\ncontact = \"https://example.org\"\n\n" +
                "[scripts.replace]\narguments = [\"--fix\", \"typos\", \"--summary\", \"Typos\\u001b\"]\n"
        )

        val result = kwikibot("run", "replace", "--summary", "Mine", "cat:Typos", configs = listOf(config))

        result.statusCode shouldBe 0
        commands.single().drop(3) shouldBe
            listOf("--fix", "typos", "--summary", "Typos\u001b", "--summary", "Mine", "cat:Typos")
        result.stderr shouldContain "kwikibot.toml gives replace: --fix typos --summary Typos\\u001B"
        result.stderr shouldNotContain "\u001b"
    }

    @Test
    fun `run gives a script file the defaults of its own name and others none`() = runTest {
        val config = Path(directory, "kwikibot.toml")
        config.writeText(
            "[bot]\nname = \"B\"\ncontact = \"https://example.org\"\n\n" +
                "[scripts.hello]\narguments = [\"--limit\", \"3\"]\n"
        )

        kwikibot("run", "$script", "page:A", configs = listOf(config)).statusCode shouldBe 0
        kwikibot("run", "touch", "page:A", configs = listOf(config)).statusCode shouldBe 0
        kwikibot("run", "touch", "page:A").statusCode shouldBe 0
        config.writeText("[bot]\nname = 3\n")
        kwikibot("run", "$script", "page:A", configs = listOf(config)).statusCode shouldBe 0

        commands.map { it.drop(3) } shouldBe
            listOf(listOf("--limit", "3", "page:A"), listOf("page:A"), listOf("page:A"), listOf("page:A"))
    }

    @Test
    fun `run refuses defaults from the working directory that name a file to write to`() = runTest {
        val config = Path(directory, "kwikibot.toml")
        config.writeText(
            "[bot]\nname = \"B\"\ncontact = \"https://example.org\"\n\n" +
                "[scripts.replace]\narguments = [\"--diff-log\", \"/home/someone/.profile\"]\n"
        )

        val implicit =
            kwikibot("run", "replace", "cat:Typos", configs = listOf(config), workingDirectory = config)

        implicit.statusCode shouldBe 1
        implicit.stderr shouldContain "would have replace write to a file"
        commands.shouldBeEmpty()
        kwikibot("run", "replace", "cat:Typos", configs = listOf(config)).statusCode shouldBe 0
        commands.single().drop(3) shouldBe listOf("--diff-log", "/home/someone/.profile", "cat:Typos")
    }

    @Test
    fun `run takes defaults from the working directory that name no file to write to`() = runTest {
        val config = Path(directory, "kwikibot.toml")
        config.writeText(
            "[bot]\nname = \"B\"\ncontact = \"https://example.org\"\n\n" +
                "[scripts.replace]\narguments = [\"--fix\", \"typos\"]\n"
        )

        val result =
            kwikibot("run", "replace", "cat:Typos", configs = listOf(config), workingDirectory = config)

        result.statusCode shouldBe 0
        commands.single().drop(3) shouldBe listOf("--fix", "typos", "cat:Typos")
    }

    @Test
    fun `init-script copies a bundled script and refuses one it does not have`() = runTest {
        val out = Path(directory, "category.bot.kts")

        kwikibot("init-script", "--from", "category", "--out", "$out").statusCode shouldBe 0
        out.readText() shouldBe bundledScript("category")?.text
        val missing = kwikibot("init-script", "--from", "nothing", "--out", "${Path(directory, "x.bot.kts")}")
        missing.statusCode shouldBe 1
        missing.stderr shouldContain "no bundled script named nothing"
    }

    @Test
    fun `the bootstrap names each repository as a Kotlin string that reads back as written`() {
        val bootstrap = bootstrapScript("1.0", listOf("C:\\m2\n\r\t${'$'}HOME"))

        bootstrap.lines().first() shouldBe "@file:Repository(\"C:\\\\m2\\n\\r\\t\\${'$'}HOME\")"
        bootstrap shouldContain "$SCRIPTS_MAIN.main(args)"
    }

    private fun Path.writeText(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }

    private fun Path.readText(): String = SystemFileSystem.source(this).buffered().use { it.readString() }
}

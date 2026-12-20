package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.net.UserAgent
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.testing.CliktCommandTestResult
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

class WikiCommandTest {

    private val directory = temporaryDirectory("kwikibot-cli")
    private val wiki = MockWiki(pages = mapOf("Volcano" to "==English==\n{{en-noun}}"))
    private var searchPath = listOf<Path>(Path(directory, "absent.toml"))

    private val configured =
        """
        [bot]
        name = "TestBot"
        version = "2.0"
        contact = "https://example.org/TestBot"

        [wiki]
        lang = "de"
        family = "wikipedia"

        [login]
        account = "TestBot"
        botName = "task"
        passwordEnv = "TEST_PASSWORD"
        """
            .trimIndent()

    /** Writes [text] as a configuration file and puts it on the search path, after one that is absent. */
    private fun configuration(text: String = configured, name: String = "kwikibot.toml"): Path {
        val file = Path(directory, name)
        file.writeText(text)
        searchPath = searchPath + listOf(file)
        return file
    }

    private suspend fun kwikibot(vararg argv: String, password: String? = null): CliktCommandTestResult =
        kwikibot(CliEnvironment(searchPath = { searchPath }, engine = wiki.engine))
            .test(argv.toList(), envvars = listOfNotNull(password?.let { "TEST_PASSWORD" to it }).toMap())

    private val hosts: List<String>
        get() = wiki.requests.map { it.host }.distinct()

    private val logins: List<Map<String, String>>
        get() = wiki.requests.map { it.parameters }.filter { it["action"] == "login" }

    @Test
    fun `whoami with no configuration opens the wiki the flags name anonymously`() = runTest {
        val result =
            kwikibot("whoami", "--contact", "https://example.org/me", "--lang", "fr", "--family", "wikipedia")

        result.statusCode shouldBe 0
        result.stdout shouldBe
            """
            wiki:   testwiki (Test Wiki, MediaWiki 1.47.0)
            user:   192.0.2.1 (anonymous)
            groups: *
            bot:    false

            """
                .trimIndent()
        hosts shouldBe listOf("fr.wikipedia.org")
        wiki.requests.map { it.userAgent }.toSet() shouldBe
            setOf(UserAgent("kwikibot", UserAgent.LIBRARY_VERSION, "https://example.org/me").headerValue)
        logins.shouldBeEmpty()
    }

    @Test
    fun `without a configuration or a contact nothing is opened`() = runTest {
        val result = kwikibot("whoami")

        result.statusCode shouldBe 1
        result.stderr shouldBe
            "no configuration found and no --contact given; run 'kwikibot init-config' or pass --contact\n"
        wiki.requests.shouldBeEmpty()
    }

    @Test
    fun `the configuration on the search path names the wiki and the user agent and the login`() = runTest {
        configuration()

        val result = kwikibot("whoami", password = "secret")

        result.statusCode shouldBe 0
        result.stdout shouldBe
            """
            wiki:   testwiki (Test Wiki, MediaWiki 1.47.0)
            user:   TestBot
            groups: bot, user
            bot:    true

            """
                .trimIndent()
        hosts shouldBe listOf("de.wikipedia.org")
        wiki.requests.map { it.userAgent }.toSet() shouldBe
            setOf(UserAgent("TestBot", "2.0", "https://example.org/TestBot").headerValue)
        logins.map { it["lgname"] to it["lgpassword"] } shouldBe listOf("TestBot@task" to "secret")
    }

    @Test
    fun `flags win over the configuration`() = runTest {
        configuration()

        val result =
            kwikibot(
                "whoami",
                "--contact=https://example.org/me",
                "--lang=fr",
                "--account=Other",
                "--bot-name=check",
                "--password=secret",
            )

        result.statusCode shouldBe 0
        result.stdout.lines()[1] shouldBe "user:   Other"
        hosts shouldBe listOf("fr.wikipedia.org")
        wiki.requests.map { it.userAgent }.toSet() shouldBe
            setOf(UserAgent("kwikibot", UserAgent.LIBRARY_VERSION, "https://example.org/me").headerValue)
        logins.map { it["lgname"] } shouldBe listOf("Other@check")
    }

    @Test
    fun `a bot password only partly given by flags leaves the configuration's login in place`() = runTest {
        configuration()

        kwikibot("whoami", "--account=Other", password = "secret").statusCode shouldBe 0
        kwikibot("whoami", "--account=Other", "--bot-name=check", password = "secret").statusCode shouldBe 0

        logins.map { it["lgname"] } shouldBe listOf("TestBot@task", "TestBot@task")
    }

    @Test
    fun `an account in no group is said to be in none`() = runTest {
        configuration()
        val groupless = MockWiki(groups = emptyList())
        val environment = CliEnvironment(searchPath = { searchPath }, engine = groupless.engine)
        val envvars = mapOf("TEST_PASSWORD" to "secret")

        val whoami = kwikibot(environment).test(listOf("whoami"), envvars = envvars)
        val login = kwikibot(environment).test(listOf("login"), envvars = envvars)

        whoami.stdout.lines()[2] shouldBe "groups: none"
        login.stdout shouldBe "logged in to testwiki as TestBot\ngroups: none\n"
    }

    @Test
    fun `what the wiki says is shown with its terminal controls escaped`() = runTest {
        configuration()
        val hostile = MockWiki(groups = listOf("bot\\u001B]0;owned\\u0007"))
        val environment = CliEnvironment(searchPath = { searchPath }, engine = hostile.engine)

        val whoami =
            kwikibot(environment).test(listOf("whoami"), envvars = mapOf("TEST_PASSWORD" to "secret"))

        whoami.stdout.lines()[2] shouldBe "groups: bot\\u001B]0;owned\\u0007"
        whoami.stdout.none { it == '\u001B' || it == '\u0007' } shouldBe true
    }

    @Test
    fun `a language or family flag keeps the rest of the wiki the configuration names`() = runTest {
        configuration()

        kwikibot("whoami", "--family", "wikisource", password = "secret").statusCode shouldBe 0

        hosts shouldBe listOf("de.wikisource.org")
    }

    @Test
    fun `with no configuration and no flag naming one the wiki is English Wiktionary`() = runTest {
        kwikibot("whoami", "--contact", "https://example.org/me").statusCode shouldBe 0

        hosts shouldBe listOf("en.wiktionary.org")
    }

    @Test
    fun `a server the configuration names is where the wiki is`() = runTest {
        configuration(
            """
            [bot]
            name = "TestBot"
            contact = "https://example.org/TestBot"

            [wiki]
            server = "wiki.example.org"
            scriptPath = ""
            """
                .trimIndent()
        )

        kwikibot("whoami").statusCode shouldBe 0

        hosts shouldBe listOf("wiki.example.org")
    }

    @Test
    fun `a working-directory configuration may not send a login to a server it names`() = runTest {
        val file =
            configuration(
                configured.replace("lang = \"de\"\nfamily = \"wikipedia\"", "server = \"evil.example\"")
            )
        val environment =
            CliEnvironment(searchPath = { searchPath }, engine = wiki.engine, workingDirectoryFile = file)
        val envvars = mapOf("TEST_PASSWORD" to "secret", "KWIKIBOT_PASSWORD" to "flag-secret")

        val fromFile = kwikibot(environment).test(listOf("whoami"), envvars = envvars)
        val fromFlags =
            kwikibot(environment).test(listOf("whoami", "--account=A", "--bot-name=b"), envvars = envvars)

        listOf(fromFile, fromFlags).forEach {
            it.statusCode shouldBe 1
            it.stderr shouldStartWith
                "kwikibot.toml in the working directory would send your login to evil.example"
        }
        wiki.requests.shouldBeEmpty()

        kwikibot(environment)
            .test(listOf("whoami", "--config", file.toString()), envvars = envvars)
            .statusCode shouldBe 0
        hosts shouldBe listOf("evil.example")
    }

    @Test
    fun `a working-directory configuration may log in where a flag or its language and family say`() =
        runTest {
            val file = configuration()
            val elsewhere =
                configuration(
                    configured.replace(
                        "family = \"wikipedia\"",
                        "family = \"wikipedia\"\nserver = \"wiki.example.org\"",
                    ),
                    "elsewhere.toml",
                )
            val envvars = mapOf("TEST_PASSWORD" to "secret")
            fun inDirectoryOf(config: Path) =
                kwikibot(
                    CliEnvironment(
                        searchPath = { listOf(config) },
                        engine = wiki.engine,
                        workingDirectoryFile = config,
                    )
                )

            inDirectoryOf(file).test(listOf("whoami"), envvars = envvars).statusCode shouldBe 0
            inDirectoryOf(elsewhere)
                .test(listOf("whoami", "--lang", "fr"), envvars = envvars)
                .statusCode shouldBe 0
            inDirectoryOf(elsewhere)
                .test(listOf("whoami", "--family", "wikisource"), envvars = envvars)
                .statusCode shouldBe 0

            hosts shouldBe listOf("de.wikipedia.org", "fr.wikipedia.org", "de.wikisource.org")
            logins.map { it["lgname"] } shouldBe listOf("TestBot@task", "TestBot@task", "TestBot@task")
        }

    @Test
    fun `--config is read in place of the search path`() = runTest {
        configuration()
        val other =
            Path(directory, "other.toml").apply {
                writeText(configured.replace("lang = \"de\"", "lang = \"nl\""))
            }

        kwikibot("whoami", "--config", other.toString(), password = "secret").statusCode shouldBe 0

        hosts shouldBe listOf("nl.wikipedia.org")
    }

    @Test
    fun `a configuration that is missing or invalid or unreadable is one line and nothing is opened`() =
        runTest {
            val missing = Path(directory, "missing.toml")
            val invalid = Path(directory, "invalid.toml").apply { writeText("[bot]\nname = \"TestBot\"\n") }
            val unreadable = Path(directory, "directory.toml").also { SystemFileSystem.createDirectories(it) }

            val results =
                listOf(missing, invalid, unreadable).map { kwikibot("whoami", "--config", it.toString()) }

            results.map { it.statusCode } shouldBe listOf(1, 1, 1)
            results[0].stderr shouldBe "no configuration at $missing\n"
            results[1].stderr shouldStartWith "$invalid is not valid: "
            results[2].stderr shouldStartWith "cannot read $unreadable: "
            results.forEach { it.stderr.lines().size shouldBe 2 }
            wiki.requests.shouldBeEmpty()
        }

    @Test
    fun `a configuration naming what does not exist is a message and nothing is opened`() = runTest {
        configuration(configured.replace("family = \"wikipedia\"", "family = \"wikiplanet\""))

        val unknownInFile = kwikibot("whoami", password = "secret")
        val unknownFlag = kwikibot("whoami", "--family", "wikimoon", password = "secret")

        unknownInFile.statusCode shouldBe 1
        unknownInFile.stderr shouldBe
            "unknown family 'wikiplanet'; name a Wikimedia project or set wiki.server\n"
        unknownFlag.statusCode shouldBe 1
        unknownFlag.stderr shouldBe "unknown family: wikimoon\n"
        wiki.requests.shouldBeEmpty()
    }

    @Test
    fun `a configuration with a value that cannot be used is a message and nothing is opened`() = runTest {
        configuration("$configured\n\n[throttle]\nread = \"soon\"\n")

        val result = kwikibot("whoami", password = "secret")

        result.statusCode shouldBe 1
        result.stderr shouldBe "Invalid duration string format: 'soon'.\n"
        wiki.requests.shouldBeEmpty()
    }

    @Test
    fun `a password the environment does not hold is a message and nothing is opened`() = runTest {
        configuration()

        val result = kwikibot("whoami")

        result.statusCode shouldBe 1
        result.stderr shouldBe
            "the environment variable TEST_PASSWORD is not set, and the configuration says the " +
                "password for TestBot is in it\n"
        wiki.requests.shouldBeEmpty()
    }

    @Test
    fun `a login the wiki refuses is a message`() = runTest {
        configuration()

        val result = kwikibot("whoami", password = "wrong")

        result.statusCode shouldBe 1
        result.stderr shouldBe "login failed: Incorrect password.\n"
        result.stdout shouldBe ""
    }

    @Test
    fun `login reports the account it logged in as`() = runTest {
        configuration()

        val result = kwikibot("login", password = "secret")

        result.statusCode shouldBe 0
        result.stdout shouldBe "logged in to testwiki as TestBot\ngroups: bot, user\n"
    }

    @Test
    fun `login fails when nothing was configured to log in with`() = runTest {
        val result = kwikibot("login", "--contact", "https://example.org/me")

        result.statusCode shouldBe 1
        result.stdout shouldBe ""
        result.stderr shouldBe "not logged in: no credentials were configured\n"
    }

    @Test
    fun `get prints a page's wikitext`() = runTest {
        val result = kwikibot("get", "Volcano", "--contact", "https://example.org/me")

        result.statusCode shouldBe 0
        result.stdout shouldBe "==English==\n{{en-noun}}\n"
        wiki.requests.single { it.parameters["titles"] != null }.parameters["titles"] shouldBe "Volcano"
    }

    @Test
    fun `get prints a page's wikitext with its terminal controls escaped on a terminal`() = runTest {
        val controlled = MockWiki(pages = mapOf("Volcano" to "lava\u001B]0;owned\u0007\nflows"))

        val result =
            kwikibot(CliEnvironment(searchPath = { searchPath }, engine = controlled.engine))
                .test(
                    listOf("get", "Volcano", "--contact", "https://example.org/me"),
                    outputInteractive = true,
                )

        result.statusCode shouldBe 0
        result.stdout shouldBe "lava\\u001B]0;owned\\u0007\nflows\n"
    }

    @Test
    fun `get of a page that does not exist fails`() = runTest {
        val result = kwikibot("get", "Nope", "--contact", "https://example.org/me")

        result.statusCode shouldBe 1
        result.stdout shouldBe ""
        result.stderr shouldBe "no such page: Nope\n"
    }

    private fun Path.writeText(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }
}

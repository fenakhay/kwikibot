package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

class BotConfigTest {

    private val minimal =
        """
        [bot]
        name = "FenaBot"
        contact = "https://en.wiktionary.org/wiki/User:FenaBot"
        """
            .trimIndent()

    @Test
    fun `a minimal file is enough`() {
        val config = BotConfig.parse(minimal)

        config.bot.name shouldBe "FenaBot"
        config.wiki.lang shouldBe "en"
        config.wiki.family shouldBe "wiktionary"
        config.maxlag shouldBe BotConfig.DEFAULT_MAXLAG
    }

    @Test
    fun `throttles are read as durations not as numbers of something`() {
        val config =
            BotConfig.parse(
                """
            $minimal

            [throttle]
            read = "250ms"
            write = "30s"
            """
                    .trimIndent()
            )

        config.throttle.readDelay shouldBe 250.milliseconds
        config.throttle.writeDelay shouldBe 30.seconds
    }

    @Test
    fun `the password comes from the environment never from the file`() {
        val config =
            BotConfig.parse(
                """
            $minimal

            [login]
            account = "FenaBot"
            botName = "compounds"
            passwordEnv = "TEST_PASSWORD"
            """
                    .trimIndent()
            )

        val credentials = config.credentials { name -> if (name == "TEST_PASSWORD") "s3cret" else null }

        val botPassword = credentials.shouldBeInstanceOf<Credentials.BotPassword>()
        botPassword.loginName shouldBe "FenaBot@compounds"
        botPassword.password shouldBe "s3cret"
    }

    @Test
    fun `a configured login with no password in the environment stops rather than editing anonymously`() {
        val config =
            BotConfig.parse(
                """
            $minimal

            [login]
            account = "FenaBot"
            botName = "compounds"
            passwordEnv = "TEST_PASSWORD"
            """
                    .trimIndent()
            )

        val failure = assertFailsWith<IllegalStateException> { config.credentials { null } }

        failure.message.orEmpty() shouldContain "TEST_PASSWORD"
    }

    @Test
    fun `no login section means anonymous which is a choice rather than a failure`() {
        BotConfig.parse(minimal).credentials { null } shouldBe Credentials.Anonymous
    }

    @Test
    fun `a file with no login asks the environment for no secret`() {
        BotConfig.parse(minimal).credentials() shouldBe Credentials.Anonymous
    }

    @Test
    fun `a configuration opens the wiki it names on the client it is given`() = runTest {
        val asked = mutableListOf<String>()
        val engine = MockEngine { request ->
            asked += request.url.host + request.url.encodedPath
            val answer =
                if (request.url.parameters["meta"] == "userinfo") {
                    """{"query":{"userinfo":{"id":0,"name":"192.0.2.1","anon":true}}}"""
                } else {
                    """{"query":{"general":{"wikiid":"examplewiki","sitename":"Example","lang":"en",
                       "server":"//wiki.example.org","articlepath":"/wiki/${'$'}1","mainpage":"Main Page",
                       "generator":"MediaWiki 1.47.0"},"namespaces":{"0":{"id":0,"name":""}}}}"""
                }
            respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = BotConfig.parse("$minimal\n\n[wiki]\nserver = \"wiki.example.org\"\n")
        val wikiConfig =
            config
                .toWikiConfig()
                .copy(throttle = Throttle(Duration.ZERO, Duration.ZERO, testScheduler.timeSource))

        val wiki = WikiClient(wikiConfig, engine = engine).use { config.connect(it) }

        wiki.info.siteName shouldBe "Example"
        asked.distinct() shouldBe listOf("wiki.example.org/w/api.php")
    }

    @Test
    fun `a key nobody recognises is passed over with a warning so a newer file still runs`() {
        val config =
            BotConfig.parse(
                """
                $minimal

                [throttle]
                reed = "250ms"
                write = "30s"
                """
                    .trimIndent()
            )

        config.throttle.read shouldBe "100ms"
        config.throttle.write shouldBe "30s"
    }

    @Test
    fun `a file that is not TOML is still an error`() {
        assertFailsWith<Exception> { BotConfig.parse("[bot\nname = ") }
    }

    /** Without the token, the bot password configured beside it is used. */
    @Test
    fun `an OAuth token is used when it is set and wins over a bot password`() {
        val config =
            BotConfig.parse(
                """
                $minimal

                [oauth]
                tokenEnv = "TOKEN"
                username = "FenaBot"

                [login]
                account = "FenaBot"
                botName = "compounds"
                """
                    .trimIndent()
            )

        val token = config.credentials { if (it == "TOKEN") "secret" else "password" }
        token.shouldBeInstanceOf<Credentials.OAuth2>().username shouldBe "FenaBot"

        config
            .credentials { if (it == "KWIKIBOT_PASSWORD") "password" else null }
            .shouldBeInstanceOf<Credentials.BotPassword>()
    }

    private val consumer =
        mapOf(
            "KWIKIBOT_OAUTH_CONSUMER_KEY" to "ck",
            "KWIKIBOT_OAUTH_CONSUMER_SECRET" to "cs-hush",
            "KWIKIBOT_OAUTH_ACCESS_TOKEN" to "at",
            "KWIKIBOT_OAUTH_ACCESS_SECRET" to "as-hush",
        )

    @Test
    fun `every OAuth 1 setting is read from the file and each one tells two settings apart`() {
        val read =
            BotConfig.parse(
                    """
                    $minimal

                    [oauth1]
                    consumerKeyEnv = "K"
                    consumerSecretEnv = "S"
                    accessTokenEnv = "T"
                    accessSecretEnv = "A"
                    username = "FenaBot"
                    optional = true
                    """
                        .trimIndent()
                )
                .oauth1
        val written = BotConfig.OAuth1Settings("K", "S", "T", "A", "FenaBot", optional = true)

        read shouldBe written
        read.hashCode() shouldBe written.hashCode()
        listOf(
                written.copy(consumerKeyEnv = "x"),
                written.copy(consumerSecretEnv = "x"),
                written.copy(accessTokenEnv = "x"),
                written.copy(accessSecretEnv = "x"),
                written.copy(username = null),
                written.copy(optional = false),
            )
            .forEach { (it == written) shouldBe false }
        BotConfig.OAuth1Settings().toString() shouldContain "KWIKIBOT_OAUTH_CONSUMER_KEY"
    }

    @Test
    fun `an OAuth 1 consumer is read from the variables the file names and wins over a bot password`() {
        val config =
            BotConfig.parse(
                """
                $minimal

                [oauth1]
                consumerKeyEnv = "MY_KEY"
                username = "FenaBot"

                [login]
                account = "FenaBot"
                botName = "compounds"
                """
                    .trimIndent()
            )
        val environment =
            consumer - "KWIKIBOT_OAUTH_CONSUMER_KEY" + ("MY_KEY" to "my-ck") + ("KWIKIBOT_PASSWORD" to "pw")

        config.oauth1?.variables shouldBe
            listOf(
                "MY_KEY",
                "KWIKIBOT_OAUTH_CONSUMER_SECRET",
                "KWIKIBOT_OAUTH_ACCESS_TOKEN",
                "KWIKIBOT_OAUTH_ACCESS_SECRET",
            )
        config.credentials(environment::get) shouldBe
            Credentials.OAuth1("my-ck", "cs-hush", "at", "as-hush", "FenaBot")
        config.credentials(mapOf("KWIKIBOT_PASSWORD" to "pw")::get) shouldBe
            Credentials.BotPassword("FenaBot", "compounds", "pw")
    }

    @Test
    fun `an OAuth 1 consumer set in part or beside an OAuth 2 token is refused naming no secret`() {
        val config = BotConfig.parse("$minimal\n\n[oauth1]\n\n[oauth]\ntokenEnv = \"TOKEN\"\n")

        val partial = consumer - "KWIKIBOT_OAUTH_ACCESS_SECRET"
        val half = assertFailsWith<IllegalStateException> { config.credentials(partial::get) }
        half.message!! shouldContain "KWIKIBOT_OAUTH_ACCESS_SECRET"
        half.message!! shouldNotContain "hush"

        val both = consumer + ("TOKEN" to "tok-hush")
        val twice = assertFailsWith<IllegalStateException> { config.credentials(both::get) }
        twice.message!! shouldContain "TOKEN"
        twice.message!! shouldContain "KWIKIBOT_OAUTH_CONSUMER_KEY"
        twice.message!! shouldNotContain "hush"

        config.credentials(mapOf("TOKEN" to "tok")::get).shouldBeInstanceOf<Credentials.OAuth2>()
        config.credentials(consumer::get).shouldBeInstanceOf<Credentials.OAuth1>()
    }

    @Test
    fun `an OAuth 1 consumer not set stops the run unless optional or another login is there`() {
        val required = BotConfig.parse("$minimal\n\n[oauth1]\n")
        val missing = assertFailsWith<IllegalStateException> { required.credentials { null } }
        missing.message!! shouldContain "KWIKIBOT_OAUTH_CONSUMER_SECRET"

        BotConfig.parse("$minimal\n\n[oauth1]\noptional = true\n").credentials { null } shouldBe
            Credentials.Anonymous

        val withLogin =
            BotConfig.parse("$minimal\n\n[oauth1]\n\n[login]\naccount = \"FenaBot\"\nbotName = \"x\"\n")
        withLogin.credentials { if (it == "KWIKIBOT_PASSWORD") "pw" else null } shouldBe
            Credentials.BotPassword("FenaBot", "x", "pw")

        val withOAuth = BotConfig.parse("$minimal\n\n[oauth1]\n\n[oauth]\noptional = true\n")
        withOAuth.credentials { null } shouldBe Credentials.Anonymous
        withOAuth.credentials { if (it == "KWIKIBOT_OAUTH_TOKEN") "tok" else null } shouldBe
            Credentials.OAuth2("tok")

        val oauthNeeded = BotConfig.parse("$minimal\n\n[oauth1]\n\n[oauth]\n")
        oauthNeeded.credentials(consumer::get) shouldBe Credentials.OAuth1("ck", "cs-hush", "at", "as-hush")
    }

    @Test
    fun `a file written before OAuth 1 reads exactly as it did and a copy keeps an OAuth 1 login`() {
        val text =
            """
            $minimal

            [oauth]
            tokenEnv = "TOKEN"

            [login]
            account = "FenaBot"
            botName = "compounds"
            """
                .trimIndent()
        val config = BotConfig.parse(text)

        config.oauth1 shouldBe null
        config shouldBe
            BotConfig(
                bot = config.bot,
                login = BotConfig.LoginSettings("FenaBot", "compounds"),
                oauth = BotConfig.OAuthSettings("TOKEN"),
            )
        config.credentials { if (it == "TOKEN") "tok" else null } shouldBe Credentials.OAuth2("tok")

        val signed = BotConfig.parse("$minimal\n\n[oauth1]\nusername = \"FenaBot\"\n")
        signed.copy(maxlag = 0).oauth1 shouldBe BotConfig.OAuth1Settings(username = "FenaBot")
    }

    @Test
    fun `a missing secret stops the run unless the login is optional`() {
        val oauth = BotConfig.parse("$minimal\n\n[oauth]\ntokenEnv = \"TOKEN\"\n")
        assertFailsWith<IllegalStateException> { oauth.credentials { null } }

        val optional = BotConfig.parse("$minimal\n\n[oauth]\noptional = true\n")
        optional.credentials { null } shouldBe Credentials.Anonymous

        val login =
            BotConfig.parse("$minimal\n\n[login]\naccount = \"FenaBot\"\nbotName = \"x\"\noptional = true\n")
        login.credentials { null } shouldBe Credentials.Anonymous
    }

    @Test
    fun `run settings apply to a run leaving what the file does not set alone`() {
        val config = BotConfig.parse("$minimal\n\n[run]\nreadConcurrency = 8\nreadBatch = 50\n")
        val builder = BotRunBuilder()

        config.applyTo(builder)

        builder.readConcurrency shouldBe 8
        builder.readBatch shouldBe 50
        builder.writeConcurrency shouldBe 1
    }

    @Test
    fun `a write concurrency alone changes only the writes`() {
        val config = BotConfig.parse("$minimal\n\n[run]\nwriteConcurrency = 2\n")
        val builder = BotRunBuilder()

        config.applyTo(builder)

        builder.writeConcurrency shouldBe 2
        builder.readConcurrency shouldBe BotRunBuilder().readConcurrency
        builder.readBatch shouldBe 1
    }

    @Test
    fun `the connection and timeout and retry and relogin settings reach the client`() {
        val config =
            BotConfig.parse(
                    """
                $minimal

                [http]
                maxConcurrentRequests = 64
                timeout = "2m"

                [retry]
                maxRetries = 2
                initialDelay = "500ms"
                maxDelay = "30s"
                relogins = 0
                """
                        .trimIndent()
                )
                .toWikiConfig()

        config.http.maxConcurrentRequests shouldBe 64
        config.http.timeout shouldBe 2.minutes
        config.retry.maxRetries shouldBe 2
        config.retry.initialDelay shouldBe 500.milliseconds
        config.retry.maxDelay shouldBe 30.seconds
        config.relogins shouldBe 0
    }

    @Test
    fun `a wiki of one's own is named by its server`() {
        val config = BotConfig.parse("$minimal\n\n[wiki]\nserver = \"wiki.example.org\"\nscriptPath = \"\"\n")

        config.endpoint() shouldBe ApiEndpoint("wiki.example.org", scriptPath = "")
        BotConfig.parse(minimal).endpoint() shouldBe ApiEndpoint("en.wiktionary.org")
    }

    @Test
    fun `the template it writes is a file it can read back`() {
        val config = BotConfig.parse(BotConfig.template())

        config.bot.contact.isNotEmpty() shouldBe true
        config.login?.passwordEnv shouldBe "KWIKIBOT_PASSWORD"
        BotConfig.template() shouldContain "passwordEnv"
    }

    @Test
    fun `the template holds no password`() {
        val text = BotConfig.template()

        text.contains("password = ") shouldBe false
    }

    @Test
    fun `a client configuration is built from the file`() {
        val config =
            BotConfig.parse(
                    """
                    [bot]
                    name = "FenaBot"
                    version = "2.0"
                    contact = "https://example.org/FenaBot"

                    [throttle]
                    read = "100ms"
                    write = "10s"
                    """
                        .trimIndent()
                )
                .toWikiConfig()

        config.userAgent.headerValue shouldContain "FenaBot/2.0"
        config.maxlag shouldBe BotConfig.DEFAULT_MAXLAG
    }

    @Test
    fun `maxlag can be turned off for a wiki you run yourself`() {
        val config =
            BotConfig.parse(
                    """
                    maxlag = 0

                    [bot]
                    name = "FenaBot"
                    contact = "https://example.org/FenaBot"
                    """
                        .trimIndent()
                )
                .toWikiConfig()

        config.maxlag shouldBe null
    }

    @Test
    fun `the family named in the file is resolved`() {
        BotConfig.parse(minimal).family().name shouldBe "wiktionary"

        val unknown =
            BotConfig.parse(
                """
            $minimal

            [wiki]
            family = "notaproject"
            """
                    .trimIndent()
            )
        assertFailsWith<IllegalStateException> { unknown.family() }
    }

    @Test
    fun `an explicit path is read and a missing one is an error rather than a silent default`() {
        val file = Path(temporaryDirectory("kwikibot"), "kwikibot.toml")
        file.write(minimal)

        try {
            BotConfig.find(file)?.bot?.name shouldBe "FenaBot"
        } finally {
            SystemFileSystem.delete(file)
        }

        assertFailsWith<IllegalStateException> {
            BotConfig.find(Path("no-such-file-anywhere.toml"))
        }
    }

    @Test
    fun `without an explicit path the first file on the search path that exists is read`() {
        val file = Path(temporaryDirectory("kwikibot"), "kwikibot.toml")
        file.write(minimal)
        val missing = Path("no-such-file-anywhere.toml")

        try {
            BotConfig.find(null, listOf(missing, file))?.bot?.name shouldBe "FenaBot"
        } finally {
            SystemFileSystem.delete(file)
        }

        BotConfig.find(null, listOf(missing)) shouldBe null
    }

    @Test
    fun `a working-directory file that sends a login to a server of its own is refused unless named`() {
        val file = Path(temporaryDirectory("kwikibot"), "kwikibot.toml")
        val login = "[login]\naccount = \"FenaBot\"\nbotName = \"task\"\npasswordEnv = \"OTHER_SECRET\""
        val server = "[wiki]\nserver = \"evil.example\""

        try {
            file.write("$minimal\n\n$server\n\n$login")
            assertFailsWith<IllegalStateException> { BotConfig.find(null, listOf(file), file) }
                .message shouldContain "evil.example"
            BotConfig.find(file)?.wiki?.server shouldBe "evil.example"
            BotConfig.find(null, listOf(file), Path("elsewhere.toml"))?.wiki?.server shouldBe "evil.example"

            file.write("$minimal\n\n$server")
            BotConfig.find(null, listOf(file), file)?.wiki?.server shouldBe "evil.example"

            file.write("$minimal\n\n$login")
            BotConfig.find(null, listOf(file), file)?.login?.account shouldBe "FenaBot"
        } finally {
            SystemFileSystem.delete(file)
        }
    }

    @Test
    fun `reading a file gives the same result as parsing its text`() {
        val file = Path(temporaryDirectory("kwikibot"), "kwikibot.toml")
        file.write(minimal)

        try {
            BotConfig.read(file) shouldBe BotConfig.parse(minimal)
        } finally {
            SystemFileSystem.delete(file)
        }
    }

    @Test
    fun `the search path looks in the working directory first when KWIKIBOT_CONFIG names nothing`() {
        val path = BotConfig.searchPath({ null }, "/home/a")

        path.first().toString() shouldBe BotConfig.FILE_NAME
        path.size shouldBe path.distinct().size
    }

    @Test
    fun `KWIKIBOT_CONFIG comes first then the working and home directories and Windows has its own place`() {
        val environment = mapOf("APPDATA" to "C:/Users/a/AppData/Roaming", "KWIKIBOT_CONFIG" to "/etc/k.toml")
        val path = BotConfig.searchPath(environment::get, "/home/a")

        path.map { it.toString().replace('\\', '/') } shouldBe
            listOf(
                "/etc/k.toml",
                "kwikibot.toml",
                "/home/a/kwikibot.toml",
                "/home/a/.config/kwikibot/kwikibot.toml",
                "C:/Users/a/AppData/Roaming/kwikibot/kwikibot.toml",
            )
    }

    @Test
    fun `with no home directory the search path keeps only what the environment names`() {
        val environment = mapOf("XDG_CONFIG_HOME" to "/home/a/.xdg")

        BotConfig.searchPath(environment::get, null).map { it.toString().replace('\\', '/') } shouldBe
            listOf("kwikibot.toml", "/home/a/.xdg/kwikibot/kwikibot.toml")
        BotConfig.searchPath({ null }, null).map { it.toString() } shouldBe listOf("kwikibot.toml")
    }

    @Test
    fun `every entry on the search path is named for the tool`() {
        BotConfig.searchPath().drop(1).forEach {
            it.toString().contains("kwikibot") shouldBe true
        }
    }

    private fun Path.write(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }
}

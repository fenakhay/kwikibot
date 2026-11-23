package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiBehaviour
import com.fenakhay.kwikibot.client.service.AbuseFilterProperty
import com.fenakhay.kwikibot.client.service.AbuseLogProperty
import com.fenakhay.kwikibot.client.service.EmailOutcome
import com.fenakhay.kwikibot.client.service.ExtensionService
import com.fenakhay.kwikibot.client.service.ParseProperty
import com.fenakhay.kwikibot.client.service.PreferenceKind
import com.fenakhay.kwikibot.client.service.TimeOrder
import com.fenakhay.kwikibot.client.service.UndeliverableReason
import com.fenakhay.kwikibot.client.service.WatchMode
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.file.UploadOutcome
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.metrics.Metrics
import com.fenakhay.kwikibot.net.metrics.MetricsListener
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.TransportListener
import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import com.fenakhay.kwikibot.protocol.ApiWarning
import com.fenakhay.kwikibot.protocol.ApiWarningListener
import com.fenakhay.kwikibot.testkit.Cassette
import com.fenakhay.kwikibot.testkit.FailOnDeprecation
import com.fenakhay.kwikibot.wikitext.Wikitext
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.request.forms.MultiPartFormDataContent
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/**
 * The library against a MediaWiki release it does not otherwise meet.
 *
 * [LiveWikiTest] reads Wikimedia, which runs the newest build. Third-party wikis run older releases, and
 * those are where a respelled value goes wrong: the new spelling does not exist yet, and the old one must be
 * sent instead. CI starts each supported release in Docker with `.github/mediawiki/start.sh` and points this
 * test at it through `KWIKI_MEDIAWIKI`. Without that variable it is skipped.
 *
 * The wiki is a throwaway, so this test also writes to it, and it is stricter than [LiveWikiTest]: any
 * warning fails the request that drew it, since every value sent should be one the release takes.
 */
@Tag("live")
@EnabledIfEnvironmentVariable(named = "KWIKI_MEDIAWIKI", matches = "https?://.+")
class LocalWikiTest {

    /** Every request the wiki answered, to check which spelling went out. */
    private val sent = CopyOnWriteArrayList<ApiRequest>()

    private val strict =
        object : ApiWarningListener {
            private val failing =
                FailOnDeprecation(
                    others = { request, warning ->
                        throw AssertionError(
                            "action=${request.action} drew a warning: $warning (${warning.code})"
                        )
                    }
                )

            override fun onWarning(request: ApiRequest, warning: ApiWarning) =
                failing.onWarning(request, warning)

            override fun onResponse(request: ApiRequest, response: JsonObject) {
                sent += request
                super.onResponse(request, response)
            }
        }

    /**
     * Runs [block] against the wiki `KWIKI_MEDIAWIKI` names, logged in through a bot password unless
     * [anonymous]. The account and the bot password default to the ones `.github/mediawiki/start.sh` sets up.
     */
    private fun onLocalWiki(
        listener: TransportListener = TransportListener.NONE,
        warnings: ApiWarningListener = strict,
        botName: String = environment("KWIKI_MEDIAWIKI_BOT") ?: "kwikibot",
        botPassword: String =
            environment("KWIKI_MEDIAWIKI_BOT_PASSWORD") ?: "kwikibotkwikibotkwikibotkwikibot",
        anonymous: Boolean = false,
        block: suspend (Wiki) -> Unit,
    ): Unit = runBlocking {
        val url = URI(System.getenv("KWIKI_MEDIAWIKI"))
        val endpoint =
            ApiEndpoint(
                server = url.authority,
                scriptPath = url.path.orEmpty().trimEnd('/'),
                secure = url.scheme == "https",
            )
        val config =
            WikiConfig(
                userAgent = UserAgent("kwikibot-localtest", "0.1.0", "https://github.com/fenakhay/kwikibot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO),
                onWarning = warnings,
                listener = listener,
            )
        val credentials =
            if (anonymous) {
                Credentials.Anonymous
            } else {
                Credentials.BotPassword(
                    account = environment("KWIKI_MEDIAWIKI_ACCOUNT") ?: "Admin",
                    botName = botName,
                    password = botPassword,
                )
            }

        WikiClient(config, credentials).use { client -> block(client.wiki(endpoint)) }
    }

    @Test
    fun `the release is one this library supports and the session is logged in`(): Unit =
        onLocalWiki { wiki ->
            println("testing against ${wiki.info.generator}")

            wiki.info.hasVersion(MediaWikiBehaviour.OLDEST_SUPPORTED) shouldBe true
            wiki.identity.isAnonymous shouldBe false
        }

    @Test
    @Suppress("DEPRECATION")
    fun `headings come back in whichever spelling of the table of contents the release takes`(): Unit =
        onLocalWiki { wiki ->
            val text = "==Alpha==\nText.\n===Beta===\nMore.\n==Gamma==\nEnd."
            val context = wiki.ref("Sandbox")

            val current = wiki.renderer.resolveText(text, context, setOf(ParseProperty.TOC_DATA)).sections
            val deprecated = wiki.renderer.resolveText(text, context, setOf(ParseProperty.SECTIONS)).sections

            current.map { it.heading } shouldBe listOf("Alpha", "Beta", "Gamma")
            current.map { it.level } shouldBe listOf(2, 3, 2)
            current.map { it.tocLevel } shouldBe listOf(1, 2, 1)
            deprecated shouldBe current

            val takesTocData = "tocdata" in wiki.paramInfo.values("parse", "prop").orEmpty()
            parsed().map { it.params["prop"] }.distinct() shouldBe
                listOf(if (takesTocData) "tocdata" else "sections")
        }

    @Test
    fun `a client counts its own requests into a registry`() {
        val metrics = Metrics()
        onLocalWiki(listener = MetricsListener(metrics)) { wiki ->
            val page = wiki.ref("Kwikibot metrics ${UUID.randomUUID()}")
            wiki.pages
                .edit(page) {
                    text = "counted"
                    summary = "kwikibot local test"
                }
                .shouldBeInstanceOf<EditOutcome.Saved>()
            wiki.pages.content(page)?.text shouldBe "counted"
        }

        val snapshot = metrics.snapshot()
        snapshot.total("kwikibot_requests_total") shouldBe sent.size.toDouble()
        snapshot.value("kwikibot_requests_total", "action" to "edit", "kind" to "write") shouldBe 1.0
        (snapshot.value("kwikibot_requests_total", "action" to "query", "kind" to "read") > 0.0) shouldBe true
        snapshot.histogram("kwikibot_request_seconds")?.count shouldBe sent.size.toLong()
        snapshot.total("kwikibot_failures_total") shouldBe 0.0
        metrics.prometheusText() shouldContain "kwikibot_requests_total{action=\"edit\",kind=\"write\"} 1\n"
    }

    @Test
    fun `a conflict names the revision it lost to`(): Unit = onLocalWiki { wiki ->
        val page = wiki.ref("Kwikibot conflict ${UUID.randomUUID()}")
        val first =
            wiki.pages
                .edit(page) {
                    text = "one"
                    summary = "s"
                }
                .shouldBeInstanceOf<EditOutcome.Saved>()
        val second =
            wiki.pages
                .edit(page) {
                    text = "two"
                    summary = "s"
                }
                .shouldBeInstanceOf<EditOutcome.Saved>()

        val conflict =
            wiki.pages.edit(page) {
                text = "three"
                summary = "s"
                baseRevision = first.revision
            }

        conflict.shouldBeInstanceOf<EditOutcome.Conflict>().currentRevision shouldBe second.revision
    }

    @Test
    fun `a page written edited and read back says what was written`(): Unit = onLocalWiki { wiki ->
        val page = wiki.ref("Kwikibot test ${UUID.randomUUID()}")

        val created =
            wiki.pages
                .edit(page) {
                    text = "==First==\nOne."
                    summary = "kwikibot local test"
                    watchlist = WatchMode.NO_CHANGE
                }
                .shouldBeInstanceOf<EditOutcome.Saved>()

        wiki.pages
            .edit(page) {
                appendText = "\n==Second==\nTwo."
                summary = "kwikibot local test"
                baseRevision = created.revision
                watchlist = WatchMode.WATCH
            }
            .shouldBeInstanceOf<EditOutcome.Saved>()

        wiki.pages.content(page)?.text shouldBe "==First==\nOne.\n==Second==\nTwo."
        wiki.renderer.sections(page).map { it.heading } shouldBe listOf("First", "Second")
        wiki.revisions.history(page).toList().size shouldBe 2
    }

    @Test
    fun `every activity list takes the properties it asks for`(): Unit = onLocalWiki { wiki ->
        wiki.pages.edit(wiki.ref("Kwikibot test ${UUID.randomUUID()}")) {
            text = "Something for the lists to find."
            summary = "kwikibot local test"
            watchlist = WatchMode.WATCH
        }

        wiki.logs.recentChanges(limit = 5).toList().isNotEmpty() shouldBe true
        wiki.logs.watchlistChanges(limit = 5).toList().isNotEmpty() shouldBe true
        wiki.logs.events(limit = 5).toList().isNotEmpty() shouldBe true
        wiki.revisions.allRevisions(limit = 5).toList().isNotEmpty() shouldBe true
        wiki.users.allUsers(limit = 5).toList().isNotEmpty() shouldBe true
        wiki.users.info(listOf("Admin")).keys shouldBe setOf("Admin")
        wiki.users.blocks(limit = 5).toList()
    }

    @Test
    fun `abuse filters are asked for in the spelling the release takes`(): Unit = onLocalWiki { wiki ->
        assumeTrue(wiki.extensions.has(ExtensionService.ABUSE_FILTER), "AbuseFilter is not installed")

        wiki.extensions.abuseFilters(properties = AbuseFilterProperty.DEFAULT).toList()

        val takesFlags = "flags" in wiki.paramInfo.values("query+abusefilters", "prop").orEmpty()
        val asked = sent.single { it.params["list"] == "abusefilters" }.params["abfprop"].orEmpty().split('|')
        if (takesFlags) {
            ("flags" in asked) shouldBe true
        } else {
            asked.containsAll(listOf("status", "private", "protected")) shouldBe true
        }
    }

    /**
     * `.github/mediawiki/start.sh` defines a filter, [ABUSE_FILTER], that does nothing but log an edit adding
     * `kwikibot-abuse-log`.
     */
    @Test
    fun `an edit a filter caught is read back from the abuse log with what the filter saw`(): Unit =
        onLocalWiki { wiki ->
            assumeTrue(wiki.extensions.has(ExtensionService.ABUSE_FILTER), "AbuseFilter is not installed")
            val filter = wiki.extensions.abuseFilters().toList().single { it.description == ABUSE_FILTER }
            val page = wiki.ref("Kwikibot abuse log ${UUID.randomUUID()}")

            val saved =
                wiki.pages
                    .edit(page) {
                        text = "Lava, kwikibot-abuse-log."
                        summary = "kwikibot local test"
                        watchlist = WatchMode.NO_CHANGE
                    }
                    .shouldBeInstanceOf<EditOutcome.Saved>()

            val entry =
                wiki.extensions
                    .abuseLog(
                        filters = setOf(filter.id.toString()),
                        page = page,
                        properties = AbuseLogProperty.entries.toSet(),
                    )
                    .toList()
                    .single()

            entry.filterId shouldBe filter.id.toString()
            entry.filter shouldBe ABUSE_FILTER
            entry.user shouldBe "Admin"
            entry.page?.title shouldBe page.title
            entry.action shouldBe "edit"
            entry.result shouldBe emptyList()
            entry.revision shouldBe saved.revision
            (entry.hidden == true) shouldBe false
            entry.wiki shouldBe null
            entry.details.shouldNotBeNull()["added_lines"].toString() shouldContain "kwikibot-abuse-log"
            val caught = entry.timestamp.shouldNotBeNull()
            wiki.extensions
                .abuseLog(user = "Admin", order = TimeOrder.OLDEST_FIRST, start = caught, end = caught)
                .toList()
                .map { it.id } shouldContain entry.id
        }

    @Test
    fun `an account that may not see the details of the abuse log is told which right it lacks`(): Unit =
        onLocalWiki(anonymous = true) { wiki ->
            assumeTrue(wiki.extensions.has(ExtensionService.ABUSE_FILTER), "AbuseFilter is not installed")

            shouldThrow<WikiError.Auth.MissingRight> {
                    wiki.extensions.abuseLog(properties = setOf(AbuseLogProperty.DETAILS)).toList()
                }
                .right shouldBe "abusefilter-log-detail"
            wiki.extensions.abuseLog(limit = 5).toList().all {
                it.filterId == null && it.revision == null
            } shouldBe true
        }

    @Test
    fun `an update never creates a page and a creation never overwrites one`(): Unit = onLocalWiki { wiki ->
        val missing = wiki.ref("Kwikibot test ${UUID.randomUUID()}")
        val existing = wiki.ref("Kwikibot test ${UUID.randomUUID()}")
        wiki.pages.edit(existing) {
            text = "Here already."
            summary = "kwikibot local test"
        }

        wiki.pages
            .edit(missing) {
                text = "Should not exist."
                summary = "kwikibot local test"
                noCreate = true
            }
            .shouldBeInstanceOf<EditOutcome.Refused>()
        wiki.pages.exists(missing) shouldBe false

        wiki.pages
            .edit(existing) {
                text = "Should not replace it."
                summary = "kwikibot local test"
                createOnly = true
            }
            .shouldBeInstanceOf<EditOutcome.Refused>()
        wiki.pages.content(existing)?.text shouldBe "Here already."
    }

    /** The test logs out to end the session from under the client, as a wiki can at any time. */
    @Test
    fun `a session the wiki ends is logged back into and the request goes through`(): Unit =
        onLocalWiki(listener = relogins) { wiki ->
            val page = wiki.ref("Kwikibot test ${UUID.randomUUID()}")

            val token = wiki.tokens.token()
            wiki.transport.call(ApiRequest(mapOf("action" to "logout", "token" to token), RequestKind.WRITE))

            wiki.pages
                .edit(page) {
                    text = "Written after the session was lost."
                    summary = "kwikibot local test"
                }
                .shouldBeInstanceOf<EditOutcome.Saved>()
            restored.size shouldBe 1
            wiki.pages.content(page)?.revisionId.shouldNotBeNull()
        }

    @Test
    fun `many texts expand in one request each as it would alone`(): Unit = onLocalWiki { wiki ->
        val texts = listOf("{{uc:alpha}}", "* {{lc:BETA}}", "{{#if:x|yes|no}}", "plain")

        val alone = texts.map { wiki.pages.expandText(it) }
        sent.clear()
        val together = wiki.pages.expandTexts(texts)

        together.map { it.text } shouldBe alone
        sent.count { it.action == "expandtemplates" } shouldBe 1
    }

    @Test
    fun `redirects to a template are every name it is used under`(): Unit = onLocalWiki { wiki ->
        val name = "Kwikibot test ${UUID.randomUUID()}"
        val template = wiki.ref("Template:$name")
        val redirect = wiki.ref("Template:$name redirect")
        wiki.pages.edit(template) {
            text = "{{{1}}}"
            summary = "kwikibot local test"
        }
        wiki.pages.edit(redirect) {
            text = "#REDIRECT [[Template:$name]]"
            summary = "kwikibot local test"
        }

        wiki.pages.redirectsTo(listOf(template)).getValue(template).map { it.title } shouldBe
            listOf(redirect.title)
        val names = wiki.templateNames(name)
        names shouldBe setOf(name, "$name redirect")

        val code = Wikitext.parse("{{$name|a}} {{$name redirect|b}} {{other}}", wiki.parseOptions())
        code.templates(names, wiki.titleRules()).map { it.rawValue("1") } shouldBe listOf("a", "b")
    }

    @Test
    fun `a fresh read is the page as it is now`(): Unit = onLocalWiki { wiki ->
        val page = wiki.ref("Kwikibot test ${UUID.randomUUID()}")
        wiki.pages.edit(page) {
            text = "Before."
            summary = "kwikibot local test"
        }
        wiki.pages.contents(listOf(page))
        wiki.pages.edit(page) {
            text = "After."
            summary = "kwikibot local test"
        }

        wiki.pages.freshContents(listOf(page)).getValue(page).text shouldBe "After."
    }

    @Test
    fun `the wiki says how it parses and names pages`(): Unit = onLocalWiki { wiki ->
        val options = wiki.parseOptions()
        val rules = wiki.titleRules()

        options.extensionTags.containsAll(listOf("pre", "nowiki")) shouldBe true
        options.protocols.contains("https://") shouldBe true
        rules.key("Template:Foo_bar") shouldBe "Foo bar"
        rules.isParserFunction("#if:x") shouldBe true
        rules.isParserFunction("PAGENAME") shouldBe true
    }

    /**
     * The wiki fetches a file of its own, which `.github/mediawiki/start.sh` lets it do from `localhost`, the
     * container itself, for a sysop. The same file again is a duplicate, stashed until it is published.
     */
    @Test
    fun `a file the wiki fetches from a URL is uploaded and a second copy waits to be published`(): Unit =
        onLocalWiki { wiki ->
            val served =
                URI("${System.getenv("KWIKI_MEDIAWIKI").trimEnd('/')}/resources/assets/mediawiki.png")
            val size = served.toURL().openStream().use { it.readBytes().size.toLong() }
            val first = wiki.ref("File:Fetched ${UUID.randomUUID()}.png")
            val second = wiki.ref("File:Fetched again ${UUID.randomUUID()}.png")

            val uploaded =
                wiki.files.uploadFromUrl(
                    COPY_SOURCE,
                    first,
                    comment = "fetched by the wiki",
                    ignoreWarnings = true,
                )

            uploaded.shouldBeInstanceOf<UploadOutcome.Uploaded>()
            wiki.files.latest(first)?.size shouldBe size

            val warned = wiki.files.uploadFromUrl(COPY_SOURCE, second, text = "the same file again")

            warned.shouldBeInstanceOf<UploadOutcome.Warned>()
            warned.isDuplicateOnly shouldBe true
            val key = warned.fileKey.shouldNotBeNull()
            wiki.files.publishStashed(key, second).shouldBeInstanceOf<UploadOutcome.Uploaded>()
            wiki.files.latest(second)?.size shouldBe size

            val refused =
                shouldThrow<WikiError.Api> {
                    wiki.files.uploadFromUrl("http://example.org/volcano.png", wiki.ref("File:Elsewhere.png"))
                }
            refused.code shouldBe "copyuploadbaddomain"
        }

    @Test
    fun `the wiki's clock is the time now and is read anew each time`(): Unit = onLocalWiki { wiki ->
        val first = wiki.meta.serverTime()
        val second = wiki.meta.serverTime()

        (first - Clock.System.now()).absoluteValue.inWholeSeconds shouldBeLessThan 60
        (second >= first) shouldBe true
        sent.count { it.params["curtimestamp"] == "1" } shouldBe 2
    }

    @Test
    fun `preferences set are read back and a reset puts them back`(): Unit = onLocalWiki { wiki ->
        val script = "userjs-kwikibot-${UUID.randomUUID()}"

        val refused = wiki.users.setPreferences(mapOf(script to "a|b=c", "rclimit" to "100"))

        refused shouldBe emptyMap()
        val read = wiki.users.preferences()
        read[script] shouldBe "a|b=c"
        read["rclimit"] shouldBe "100"
        sent.last { it.action == "options" }.params["change"].orEmpty().startsWith("\u001f") shouldBe true

        wiki.users.setPreferences(mapOf("rclimit" to null))
        wiki.users.resetPreferences(setOf(PreferenceKind.USERJS))

        val reset = wiki.users.preferences()
        reset shouldNotContainKey script
        reset["rclimit"] shouldBe "50"
    }

    @Test
    fun `the preferences the wiki will not take are named with its reason`(): Unit =
        onLocalWiki(warnings = ApiWarningListener.NONE) { wiki ->
            val refused =
                wiki.users.setPreferences(
                    mapOf("kwikibot-no-such-preference" to "1", "gender" to "nonsense", "rclimit" to "50")
                )

            refused.keys shouldContainExactly setOf("kwikibot-no-such-preference", "gender")
            wiki.users.preferences()["gender"] shouldBe "unknown"
        }

    /**
     * `.github/mediawiki/start.sh` gives the account and `Mailbox` confirmed addresses, and the container a
     * sendmail that swallows what it is given, so the wiki sends without anything leaving it.
     */
    @Test
    fun `an email is sent to an account with an address and not to one that does not exist`(): Unit =
        onLocalWiki { wiki ->
            wiki.users.email("Mailbox", "kwikibot", "A test message.") shouldBe EmailOutcome.Sent
            wiki.users.email("Mailbox", "kwikibot", "Copied.", ccMe = true) shouldBe EmailOutcome.Sent

            val nobody = wiki.users.email("Kwikibot nobody ${UUID.randomUUID()}", "kwikibot", "Lost.")

            nobody.shouldBeInstanceOf<EmailOutcome.Undeliverable>().reason shouldBe
                UndeliverableReason.NO_SUCH_USER
            sent.filter { it.action == "emailuser" }.all { it.kind == RequestKind.WRITE } shouldBe true
        }

    @Test
    fun `a bot password without the sendemail grant is told it lacks the sendemail right`(): Unit =
        onLocalWiki(botName = "nomail", botPassword = "nomailnomailnomailnomailnomailno") { wiki ->
            shouldThrow<WikiError.Auth.MissingRight> { wiki.users.email("Mailbox", "kwikibot", "Refused.") }
                .right shouldBe "sendemail"
        }

    @Test
    fun `a wiki without CentralAuth says so when asked for a global account`(): Unit = onLocalWiki { wiki ->
        shouldThrow<WikiError.Configuration.MissingExtension> { wiki.extensions.globalUser() }
            .extension shouldBe ExtensionService.CENTRAL_AUTH
    }

    @Test
    fun `a session recorded against the wiki replays from its cassette without the wiki`(): Unit =
        runBlocking {
            val url = URI(System.getenv("KWIKI_MEDIAWIKI"))
            val endpoint = ApiEndpoint(url.authority, url.path.orEmpty().trimEnd('/'), url.scheme == "https")
            val password = environment("KWIKI_MEDIAWIKI_BOT_PASSWORD") ?: "kwikibotkwikibotkwikibotkwikibot"
            val credentials =
                Credentials.BotPassword(
                    account = environment("KWIKI_MEDIAWIKI_ACCOUNT") ?: "Admin",
                    botName = environment("KWIKI_MEDIAWIKI_BOT") ?: "kwikibot",
                    password = password,
                )
            val config =
                WikiConfig(
                    userAgent =
                        UserAgent("kwikibot-localtest", "0.1.0", "https://github.com/fenakhay/kwikibot"),
                    throttle = Throttle(Duration.ZERO, Duration.ZERO),
                    onWarning = strict,
                )
            val directory = Files.createTempDirectory("kwikibot-cassette")
            val image = noiseImage()
            val name = "Kwikibot cassette ${UUID.randomUUID()}"
            val cassette = kotlinx.io.files.Path(directory.resolve("session.json").toString())

            suspend fun session(engine: HttpClientEngine): List<Any?> =
                WikiClient(config, credentials, engine).use { client ->
                    val wiki = client.wiki(endpoint)
                    val page = wiki.ref(name)
                    val saved =
                        wiki.pages.edit(page) {
                            text = "Recorded."
                            summary = "kwikibot cassette test"
                            watchlist = WatchMode.NO_CHANGE
                        }
                    val read = wiki.pages.content(page)
                    val uploaded =
                        wiki.files.upload(
                            kotlinx.io.files.Path(image.toString()),
                            wiki.ref("File:$name.png"),
                            comment = "kwikibot cassette test",
                        )
                    listOf(wiki.identity.name, saved, read?.text, read?.revisionId, uploaded)
                }

            val recorder = Cassette.record(cassette)
            val recorded = session(recorder.engine())
            recorder.save()
            recorder.close()
            val replayed = Cassette.replay(cassette).use { session(it.engine()) }

            recorded[2] shouldBe "Recorded."
            recorded[4].shouldBeInstanceOf<UploadOutcome.Uploaded>()
            replayed shouldBe recorded
            val text = Files.readString(directory.resolve("session.json"))
            text shouldNotContain password
            text shouldNotContain "lgpassword"
            text shouldContain "\"csrftoken\": \"[redacted]+\\\\\""
            Regex(""""[a-z]*token": "[0-9a-f]{8,}""").find(text) shouldBe null
        }

    /** A PNG of noise no earlier run drew, so the wiki does not refuse it as a duplicate. */
    private fun noiseImage(): java.nio.file.Path {
        val image = BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB)
        val noise = Random(UUID.randomUUID().mostSignificantBits)
        for (x in 0 until image.width) for (y in 0 until image.height) image.setRGB(x, y, noise.nextInt())
        val file = Files.createTempFile("kwikibot-cassette", ".png")
        Files.write(file, ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray())
        return file
    }

    @Test
    fun `a chunk whose answer was lost is recognised and the upload carries on`(): Unit =
        uploadLosingAnswerTo(multipartRequest = 2)

    @Test
    fun `a last chunk whose answer was lost starts the upload again`(): Unit =
        uploadLosingAnswerTo(multipartRequest = 3)

    /**
     * Uploads a file in three chunks, the wiki storing the given request but its answer never arriving.
     *
     * The image is noise no earlier run drew, so running the tests again on the same wiki is not refused as a
     * duplicate of the last upload.
     */
    private fun uploadLosingAnswerTo(multipartRequest: Int): Unit = runBlocking {
        val image = BufferedImage(1200, 1200, BufferedImage.TYPE_INT_RGB)
        val noise = Random(UUID.randomUUID().mostSignificantBits)
        for (x in 0 until image.width) for (y in 0 until image.height) image.setRGB(x, y, noise.nextInt())
        val file = Files.createTempFile("kwikibot-upload", ".png")
        Files.write(file, ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray())

        val url = URI(System.getenv("KWIKI_MEDIAWIKI"))
        val credentials =
            Credentials.BotPassword(
                account = environment("KWIKI_MEDIAWIKI_ACCOUNT") ?: "Admin",
                botName = environment("KWIKI_MEDIAWIKI_BOT") ?: "kwikibot",
                password = environment("KWIKI_MEDIAWIKI_BOT_PASSWORD") ?: "kwikibotkwikibotkwikibotkwikibot",
            )
        val http = WikiHttpClient.create(credentials = credentials)
        var multipart = 0
        http.plugin(HttpSend).intercept { request ->
            val call = execute(request)
            if (request.body is MultiPartFormDataContent && ++multipart == multipartRequest) {
                throw IOException("the answer was lost")
            }
            call
        }
        val config =
            WikiConfig(
                userAgent = UserAgent("kwikibot-localtest", "0.1.0", "https://github.com/fenakhay/kwikibot"),
                throttle = Throttle(Duration.ZERO, Duration.ZERO),
            )

        WikiClient(config, credentials, httpClient = http).use { client ->
            val wiki =
                client.wiki(
                    ApiEndpoint(url.authority, url.path.orEmpty().trimEnd('/'), url.scheme == "https")
                )
            val target = wiki.ref("File:Lost ${UUID.randomUUID()}.png")
            val size = Files.size(file)

            val outcome =
                wiki.files.upload(
                    kotlinx.io.files.Path(file.toString()),
                    target,
                    comment = "testing a lost answer",
                    chunkSize = (size / 3 + 1).toInt(),
                )

            outcome.shouldBeInstanceOf<UploadOutcome.Uploaded>()
            wiki.files.latest(target)?.size shouldBe size
        }
    }

    private val restored = CopyOnWriteArrayList<String>()

    private val relogins =
        object : TransportListener {
            override fun onRelogin(identity: Identity) {
                restored += identity.name
            }
        }

    private fun parsed(): List<ApiRequest> = sent.filter { it.action == "parse" }

    /** A setting, where the build passes an unset one as empty. */
    private fun environment(name: String): String? = System.getenv(name)?.ifEmpty { null }

    private companion object {
        /** A file every MediaWiki serves, at the address the wiki reaches itself by inside its container. */
        const val COPY_SOURCE = "http://localhost/resources/assets/mediawiki.png"

        /** The description of the filter `.github/mediawiki/start.sh` defines. */
        const val ABUSE_FILTER = "kwikibot abuse log test"
    }
}
